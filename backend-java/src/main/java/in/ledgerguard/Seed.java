package in.ledgerguard;

import java.util.*;
import java.time.temporal.ChronoUnit;
import org.springframework.boot.*;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;

@Component
@ConditionalOnProperty(name="demo",havingValue="true")
class Seed implements ApplicationRunner {
    final Ledger ledger;
    Seed(Ledger ledger){this.ledger=ledger;}

    @Transactional
    public void run(ApplicationArguments args){
        var db=ledger.jdbc();
        db.queryForMap("select * from audit_head where singleton=1 for update");
        if(db.queryForObject("select count(*) from users",Long.class)>0) return;
        var ids=new ArrayList<UUID>();
        var hash=new BCryptPasswordEncoder().encode("Sandbox-2027");
        for(var f:db.queryForList("select * from demo_fixtures order by slot")){
            int slot=(int)f.get("slot");
            var owner=UUID.randomUUID();
            db.update("insert into users(id,full_name,email,password_hash,role) values(?,?,?,?,?)",
                owner,f.get("name"),f.get("email"),hash,slot==0?"ADMIN":"USER");
            if(slot==0) continue;
            for(int j=0;j<2;j++){
                UUID id=UUID.randomUUID(); ids.add(id);
                db.update("insert into accounts(id,account_number,user_id,balance_paise,created_at) values(?,?,?,?,?)",
                    id,"LG-100"+slot+"-"+(4071+ids.size()*109),owner,(long)f.get("opening_paise")/(1+j*3),
                    Ledger.utc(Ledger.now().minus(240,ChronoUnit.DAYS)));
            }
        }
        String[] notes={"Studio rent","Weekend groceries","Project advance","Metro pass","Dinner split","Book order"};
        for(int i=0;i<26;i++){
            int s=i%4;
            int n=i==24||i==19?55:i==22||i==10?91:7+i%14;
            var p=new Payment(ids.get(s),ids.get((s+2)%4),n>40?3250000:12500+((i*39171L)%310000),
                notes[i%6],i%3==0?"WEB":"UPI","home","Mumbai",false);
            ledger.post(ledger.pair(p),p,"historical-"+i,new Risk.Score(n,
                List.of(n>40?"Amount spike on unfamiliar device":"Usual payment pattern"),"DEMO_SEED"),
                Ledger.now().minusSeconds((26-i)*22100L));
        }
    }
}

