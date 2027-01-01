package in.ledgerguard;

import java.util.*;
import java.time.*;
import java.time.temporal.ChronoUnit;
import jakarta.validation.constraints.*;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

record Payment(@NotNull UUID from,@NotNull UUID to,@Positive @Max(9007199254740991L) long amountPaise,
               @NotBlank @Pattern(regexp="[\\p{L}\\p{N} .,'/-]{1,120}") String description,
               @NotNull @Pattern(regexp="WEB|UPI|API|CARD") String channel,
               @NotNull @Pattern(regexp="[A-Za-z0-9_-]{1,64}") String device,
               @NotBlank @Pattern(regexp="[A-Za-z -]{2,60}") String city, boolean night){}
record Receipt(UUID id,String status,int riskScore,List<String> reasons,String scoringMode,
               Payment payment,String key,Instant createdAt){}
record Result(Receipt receipt,boolean replay){}

@Service
class Ledger {
    static final ZoneId IST=ZoneId.of("Asia/Kolkata");
    final JdbcTemplate db;
    final Accounts accounts;
    final Audit audit;
    final Risk risk;
    final ObjectMapper json;
    final boolean demo;
    Ledger(JdbcTemplate db,Accounts accounts,Audit audit,Risk risk,ObjectMapper json,@Value("${demo}") boolean demo){
        this.db=db; this.accounts=accounts; this.audit=audit; this.risk=risk; this.json=json; this.demo=demo;
    }
    JdbcTemplate jdbc(){return db;}
    Accounts repository(){return accounts;}
    Audit chain(){return audit;}
    boolean sandbox(){return demo;}
    String encode(Object value){
        try{return json.writeValueAsString(value);}
        catch(Exception e){throw new IllegalStateException(e);}
    }
    Receipt decode(String receipt){
        try{return json.readValue(receipt,Receipt.class);}
        catch(Exception e){throw new IllegalStateException(e);}
    }
    static Instant now(){return Instant.now().truncatedTo(ChronoUnit.MICROS);}
    static OffsetDateTime utc(Instant t){return t.atOffset(ZoneOffset.UTC);}
    Account lock(UUID id){return accounts.lock(id).orElseThrow(()->new Fault(404,"Account unavailable"));}
    // Keep the lock order identical even for opposite directions and approvals.
    Account[] pair(Payment p){
        if(p.from().equals(p.to())) throw new Fault(400,"Choose a different recipient");
        boolean forward=p.from().compareTo(p.to())<0;
        var first=lock(forward?p.from():p.to());
        var second=lock(forward?p.to():p.from());
        return forward?new Account[]{first,second}:new Account[]{second,first};
    }
    void check(Account[] a,long amount){
        if(amount<=0) throw new Fault(400,"Enter a positive amount");
        if(!a[0].status.equals("ACTIVE") || !a[1].status.equals("ACTIVE")) throw new Fault(409,"Account frozen");
        if(a[0].balancePaise<amount) throw new Fault(422,"Insufficient funds");
        if(a[1].balancePaise>9007199254740991L-amount) throw new Fault(422,"Recipient limit exceeded");
    }
    void settle(Account[] a,UUID id,long amount,Instant at){
        check(a,amount);
        a[0].balancePaise-=amount; a[1].balancePaise+=amount;
        for(int i=0;i<2;i++) db.update("insert into ledger_entries values(?,?,?,?,?,?,?)",
            UUID.randomUUID(),id,a[i].id,i==0?"DEBIT":"CREDIT",amount,a[i].balancePaise,utc(at));
    }
    Risk.Signals signals(Payment p,Account sender,Instant at){
        if(demo && p.device().startsWith("sim-")) return new Risk.Signals(p.amountPaise(),150000,1,p.night()?2:14,true,!p.city().equals("Mumbai"),240,p.channel());
        var history=db.queryForMap("""
            select count(case when created_at>=? then 1 end) as recent,
            coalesce(floor(avg(case when status='COMPLETED' then cast(amount_paise as decimal(24,0)) end)),100000) as typical,
            count(case when device_id=? and status='COMPLETED' then 1 end) as devices,
            count(case when geo_city=? and status='COMPLETED' then 1 end) as cities
            from transactions where from_account_id=? and created_at>=?
            """,utc(at.minusSeconds(600)),p.device(),p.city(),sender.id,utc(at.minus(30,ChronoUnit.DAYS)));
        return new Risk.Signals(p.amountPaise(),((Number)history.get("typical")).longValue(),
            ((Number)history.get("recent")).intValue(),demo && p.night()?2:at.atZone(IST).getHour(),
            (long)history.get("devices")==0,(long)history.get("cities")==0,
            Math.max(0,ChronoUnit.DAYS.between(sender.createdAt,at)),p.channel());
    }
    @Transactional
    public Result transfer(UUID owner,Payment p,String key){
        if(!key.matches("[A-Za-z0-9_.:-]{8,100}")) throw new Fault(400,"Use an 8–100 character idempotency key");
        if(p.night() && !demo) throw new Fault(400,"Simulation disabled");
        var a=pair(p);
        if(!a[0].userId.equals(owner)) throw new Fault(403,"Sender is not your account");
        var old=db.queryForList("select receipt from transactions where idempotency_key=?",String.class,key);
        if(!old.isEmpty()){
            var original=decode(old.get(0));
            if(!original.payment().equals(p)) throw new Fault(409,"Key already used for another payment");
            return new Result(original,true);
        }
        check(a,p.amountPaise());
        var score=risk.score(signals(p,a[0],now()));
        return new Result(post(a,p,key,score,now()),false);
    }
    Receipt post(Account[] a,Payment p,String key,Risk.Score score,Instant at){
        var id=UUID.randomUUID();
        var receipt=new Receipt(id,score.status(),score.score(),score.reasons(),score.mode(),p,key,at);
        db.update("""
            insert into transactions(id,idempotency_key,from_account_id,to_account_id,amount_paise,
            description,channel,device_id,geo_city,status,fraud_score,fraud_reasons,scoring_mode,created_at,request_json,receipt)
            values(?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?)
            """,id,key,p.from(),p.to(),p.amountPaise(),p.description(),p.channel(),p.device(),p.city(),score.status(),
            score.score(),encode(score.reasons()),score.mode(),utc(at),encode(p),encode(receipt));
        if(score.status().equals("COMPLETED")) settle(a,id,p.amountPaise(),at);
        audit.append(score.status(),id,encode(receipt),at);
        return receipt;
    }
    @Transactional
    public Map<String,String> decide(UUID id,UUID admin,String decision){
        var list=db.queryForList("select status,receipt from transactions where id=? for update",id);
        if(list.isEmpty()) throw new Fault(404,"Payment unavailable");
        var row=list.get(0);
        if(!row.get("status").equals("FLAGGED_REVIEW")) throw new Fault(409,"Already reviewed");
        var payment=decode((String)row.get("receipt")).payment();
        var at=now();
        if("APPROVE".equals(decision)) settle(pair(payment),id,payment.amountPaise(),at);
        else if(!"REJECT".equals(decision)) throw new Fault(400,"Choose APPROVE or REJECT");
        String status=decision.equals("APPROVE")?"COMPLETED":"BLOCKED";
        db.update("update transactions set status=?,reviewed_by=?,reviewed_at=? where id=?",status,admin,utc(at),id);
        audit.append(decision,id,encode(Map.of("admin",admin,"status",status)),at);
        return Map.of("status",status);
    }
}

