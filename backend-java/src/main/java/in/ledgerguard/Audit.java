package in.ledgerguard;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.stereotype.Service;
import java.util.*;
import java.time.*;
import java.nio.charset.StandardCharsets;
import java.security.*;

@Service
class Audit {
    private final JdbcTemplate db;
    Audit(JdbcTemplate db){this.db=db;}
    record Check(boolean valid,long totalRecords,Long brokenAtId){}
    static String hash(String prev,String type,UUID entity,String payload,Instant at){
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256")
                .digest((prev+type+entity+payload+at).getBytes(StandardCharsets.UTF_8)));
        } catch(NoSuchAlgorithmException e){throw new IllegalStateException(e);}
    }
    // Hold the single chain tip until the enclosing posting transaction commits.
    @Transactional
    public void append(String type,UUID entity,String payload,Instant at){
        var head=db.queryForMap("select * from audit_head where singleton=1 for update");
        long id=(long)head.get("last_id")+1;
        String prev=(String)head.get("last_hash");
        String digest=hash(prev,type,entity,payload,at);
        db.update("insert into audit_logs values(?,?,?,?,?,?,?)",id,type,entity,payload,prev,digest,at.atOffset(ZoneOffset.UTC));
        db.update("update audit_head set last_id=?,last_hash=? where singleton=1",id,digest);
    }
    @Transactional
    public Check verify(){
        var head=db.queryForMap("select * from audit_head where singleton=1 for update");
        long count=db.queryForObject("select count(*) from audit_logs",Long.class);
        return db.query("select * from audit_logs order by id",rs->{
            String prev="0".repeat(64);
            long id=0;
            while(rs.next()){
                id++;
                String digest=hash(prev,rs.getString("event_type"),rs.getObject("entity_id",UUID.class),
                    rs.getString("payload_json"),rs.getTimestamp("created_at").toInstant());
                if(id!=rs.getLong("id") || !prev.equals(rs.getString("prev_hash")) || !digest.equals(rs.getString("record_hash")))
                    return new Check(false,count,id);
                prev=digest;
            }
            if(id!=(long)head.get("last_id") || !prev.equals(head.get("last_hash"))) return new Check(false,count,id+1);
            return new Check(true,count,null);
        });
    }
    @Transactional
    public Check simulate(boolean reset){
        if(reset) db.update("update audit_logs set payload_json='{}' where event_type='TEST' and payload_json='{\"edited\":true}'");
        else {
            append("TEST",UUID.randomUUID(),"{}",Instant.now().truncatedTo(java.time.temporal.ChronoUnit.MICROS));
            db.update("update audit_logs set payload_json='{\"edited\":true}' where id=(select last_id from audit_head)");
        }
        return verify();
    }
}
