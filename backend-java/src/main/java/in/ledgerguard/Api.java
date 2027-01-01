package in.ledgerguard;

import jakarta.validation.Valid;
import java.util.*;
import java.time.*;
import org.springframework.http.ResponseEntity;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/v1")
public class Api {
    private final Ledger ledger;
    private final JdbcTemplate db;
    private final Accounts accounts;
    private final Audit audit;
    private final Limiter limiter;
    Api(Ledger ledger,JdbcTemplate db,Accounts accounts,Audit audit,Limiter limiter){
        this.ledger=ledger; this.db=db; this.accounts=accounts; this.audit=audit; this.limiter=limiter;
    }
    static UUID owner(Jwt user){return UUID.fromString(user.getSubject());}
    static boolean admin(Jwt user){return "ADMIN".equals(user.getClaimAsString("role"));}
    static int offset(int page){if(page<0 || page>100000) throw new Fault(400,"Invalid page");return page*20;}

    @GetMapping("/accounts") List<Account> accounts(@AuthenticationPrincipal Jwt user){
        return admin(user)?accounts.findAll():accounts.findByUserIdOrderByAccountNumber(owner(user));
    }
    @PostMapping("/accounts") Account open(@AuthenticationPrincipal Jwt user){
        limiter.check("open"+user.getSubject(),4);
        var id=UUID.randomUUID();
        db.update("insert into accounts(id,account_number,user_id,balance_paise) values(?,?,?,0)",
            id,"LG-"+id.toString().substring(0,13).toUpperCase(Locale.ROOT),owner(user));
        return accounts.findById(id).orElseThrow();
    }
    @GetMapping("/recipients") List<Map<String,Object>> recipients(@AuthenticationPrincipal Jwt user){
        return db.queryForList("""
            select a.id,a.account_number,u.full_name from accounts a join users u on u.id=a.user_id
            where a.user_id=? or (?=true and u.email in ('user@ledgerguard.demo','tara@ledgerguard.demo'))
            order by a.account_number
            """,owner(user),ledger.sandbox());
    }
    @GetMapping("/accounts/{id}/ledger") List<Map<String,Object>> entries(@AuthenticationPrincipal Jwt user,@PathVariable UUID id){
        if(!admin(user) && !accounts.findById(id).map(a->a.userId.equals(owner(user))).orElse(false))
            throw new Fault(404,"Account unavailable");
        return db.queryForList("""
            select t.id,t.description,d.amount_paise as debit,c.amount_paise as credit,d.created_at,
            a.account_number as sender,b.account_number as recipient
            from transactions t join accounts a on a.id=t.from_account_id join accounts b on b.id=t.to_account_id
            left join ledger_entries d on d.transaction_id=t.id and d.entry_type='DEBIT'
            left join ledger_entries c on c.transaction_id=t.id and c.entry_type='CREDIT'
            where (a.id=? or b.id=?) and t.status='COMPLETED' order by d.created_at desc
            """,id,id);
    }
    @PostMapping("/transfers") ResponseEntity<Receipt> transfer(@AuthenticationPrincipal Jwt user,
            @RequestHeader("Idempotency-Key") String key,@RequestBody @Valid Payment payment){
        limiter.check("send"+user.getSubject(),30);
        var result=ledger.transfer(owner(user),payment,key);
        return ResponseEntity.ok().header("X-Idempotent-Replay",Boolean.toString(result.replay())).body(result.receipt());
    }

    static final String SOURCE=" from transactions t join accounts a on a.id=t.from_account_id join accounts b on b.id=t.to_account_id where ";
    static final String SELECT="select t.id,t.description,t.amount_paise,t.channel,t.status,t.fraud_score,t.fraud_reasons,t.scoring_mode,t.created_at,t.reviewed_at,a.account_number as sender,b.account_number as recipient";
    String scope(Jwt user,List<Object> args){
        if(admin(user))return "1=1";
        args.add(owner(user)); args.add(owner(user)); return "(a.user_id=? or b.user_id=?)";
    }
    @GetMapping("/transactions") List<Map<String,Object>> transactions(@AuthenticationPrincipal Jwt user,
        @RequestParam(defaultValue="0") int page,@RequestParam(defaultValue="") String status,
        @RequestParam(required=false) UUID account,@RequestParam(defaultValue="") String search){
        var args=new ArrayList<Object>();
        String query=SELECT+SOURCE+scope(user,args);
        if(!status.isEmpty()){query+=" and t.status=?";args.add(status);}
        if(account!=null){query+=" and (a.id=? or b.id=?)";args.add(account);args.add(account);}
        if(!search.isBlank()){
            if(search.length()>100) throw new Fault(400,"Search is too long");
            query+=" and lower(concat(t.description,' ',a.account_number,' ',b.account_number)) like ?";
            args.add("%"+search.toLowerCase(Locale.ROOT)+"%");
        }
        args.add(offset(page));
        return db.queryForList(query+" order by t.created_at desc,t.id limit 20 offset ?",args.toArray());
    }
    @GetMapping("/transactions/{id}") Map<String,Object> one(@AuthenticationPrincipal Jwt user,@PathVariable UUID id){
        var args=new ArrayList<Object>();
        String query=SELECT+SOURCE+scope(user,args)+" and t.id=?";
        args.add(id);
        return db.queryForList(query,args.toArray()).stream().findFirst().orElseThrow(()->new Fault(404,"Payment unavailable"));
    }
    @GetMapping("/fraud/review-queue") List<Map<String,Object>> queue(@AuthenticationPrincipal Jwt user){
        return transactions(user,0,"FLAGGED_REVIEW",null,"");
    }
    record Decision(String decision){}
    @PostMapping("/fraud/{id}/decision") Map<String,String> decide(@AuthenticationPrincipal Jwt user,
            @PathVariable UUID id,@RequestBody Decision decision){
        return ledger.decide(id,owner(user),decision.decision());
    }
    @GetMapping("/analytics/summary") Map<String,Object> summary(@AuthenticationPrincipal Jwt user){
        var args=new ArrayList<Object>();
        var date=LocalDate.now(Ledger.IST);
        var start=date.minusDays(6);
        args.add(date.atStartOfDay(Ledger.IST).toOffsetDateTime());
        String source=SOURCE+scope(user,args);
        var result=new LinkedHashMap<>(db.queryForMap("""
            select count(case when t.created_at>=? then 1 end) as today,
            count(case when t.status='COMPLETED' then 1 end) as completed,
            count(case when t.status='FLAGGED_REVIEW' then 1 end) as flagged,
            count(case when t.status='BLOCKED' then 1 end) as blocked,
            coalesce(sum(case when t.status='BLOCKED' then t.amount_paise end),0) as saved,
            coalesce(sum(case when t.status='COMPLETED' then t.amount_paise end),0) as volume,
            count(case when t.fraud_score<40 then 1 end) as low_risk,
            count(case when t.fraud_score between 40 and 69 then 1 end) as medium_risk,
            count(case when t.fraud_score>=70 then 1 end) as high_risk
            """+source,args.toArray()));
        args.remove(0);args.add(start.atStartOfDay(Ledger.IST).toOffsetDateTime());
        long[] amounts=new long[7]; int[] risky=new int[7];
        db.query("select t.created_at,t.status,t.amount_paise,t.fraud_score"+source+" and t.created_at>=?",rs->{
            int day=(int)(rs.getTimestamp(1).toInstant().atZone(Ledger.IST).toLocalDate().toEpochDay()-start.toEpochDay());
            if(day>=0 && day<7){
                if("COMPLETED".equals(rs.getString(2))) amounts[day]=Math.addExact(amounts[day],rs.getLong(3));
                if(rs.getInt(4)>=40) risky[day]++;
            }
        },args.toArray());
        result.put("start",start); result.put("amounts",amounts); result.put("risky",risky);
        return result;
    }
    @GetMapping("/audit/logs") List<Map<String,Object>> logs(@RequestParam(defaultValue="0") int page){
        return db.queryForList("select id,event_type,entity_id,prev_hash,record_hash,created_at from audit_logs order by id desc limit 20 offset ?",offset(page));
    }
    @GetMapping("/audit/verify") Audit.Check verify(){return audit.verify();}
    @PostMapping({"/audit/simulate-tamper","/audit/reset"}) Audit.Check simulate(jakarta.servlet.http.HttpServletRequest request){
        if(!ledger.sandbox()) throw new Fault(403,"Simulation disabled");
        return audit.simulate(request.getRequestURI().endsWith("/reset"));
    }
}

