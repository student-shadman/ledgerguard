package in.ledgerguard;

import java.util.*;
import java.util.concurrent.*;
import org.junit.jupiter.api.*;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.test.web.servlet.MockMvc;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;
import static org.junit.jupiter.api.Assertions.*;

@SpringBootTest(properties={"fraud=http://127.0.0.1:1","demo=true"})
@AutoConfigureMockMvc
class LedgerTest {
    @Autowired Ledger ledger;
    @Autowired MockMvc mvc;
    UUID a,b,owner;
    @BeforeEach void setup(){
        var list=ledger.jdbc().queryForList("select id from accounts order by account_number",UUID.class);
        a=list.get(0); b=list.get(1); owner=getAccount(a).userId;
    }
    Account getAccount(UUID id){return ledger.repository().findById(id).orElseThrow();}
    Payment payment(UUID from,UUID to,long n){return new Payment(from,to,n,"Tea","UPI","home","Mumbai",false);}
    Result send(Payment p){return ledger.transfer(owner,p,UUID.randomUUID().toString());}
    long count(String table){return ledger.jdbc().queryForObject("select count(*) from "+table,Long.class);}
    @Test void doubleEntry(){
        long before=count("ledger_entries");
        send(payment(a,b,25));
        assertEquals(before+2,count("ledger_entries"));
        assertEquals(0L,ledger.jdbc().queryForObject("""
            select count(*) from (select transaction_id from ledger_entries group by transaction_id
            having count(*)<>2 or sum(case when entry_type='DEBIT' then -amount_paise else amount_paise end)<>0) issues
            """,Long.class));
    }
    @Test void rollback(){
        long balance=getAccount(a).balancePaise,entries=count("ledger_entries"),tx=count("transactions");
        assertThrows(Fault.class,()->send(payment(a,b,balance+1)));
        assertEquals(balance,getAccount(a).balancePaise);
        assertEquals(entries,count("ledger_entries"));assertEquals(tx,count("transactions"));
    }
    @Test void replay() throws Exception {
        String login=mvc.perform(post("/api/v1/auth/login").contentType("application/json")
            .content("{\"email\":\"user@ledgerguard.demo\",\"password\":\"Sandbox-2027\"}"))
            .andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
        String token="Bearer "+new com.fasterxml.jackson.databind.ObjectMapper().readTree(login).get("token").asText();
        long before=getAccount(a).balancePaise;
        String first=null;
        for(int i=0;i<2;i++){
            String body=mvc.perform(post("/api/v1/transfers").header("Authorization",token)
                .header("Idempotency-Key","demo-key-1").contentType("application/json")
                .content(ledger.encode(payment(a,b,100))))
                .andExpect(status().isOk()).andExpect(header().string("X-Idempotent-Replay",String.valueOf(i==1)))
                .andReturn().getResponse().getContentAsString();
            if(i==0) first=body; else assertEquals(first,body);
        }
        assertEquals(before-100,getAccount(a).balancePaise);
        mvc.perform(get("/api/v1/fraud/review-queue").header("Authorization",token)).andExpect(status().isForbidden());
        mvc.perform(get("/api/v1/accounts")).andExpect(status().isUnauthorized());
    }
    @Test void concurrent() throws Exception {
        var pool=Executors.newFixedThreadPool(10);
        long x=getAccount(a).balancePaise,y=getAccount(b).balancePaise,entries=count("ledger_entries");
        try{
            var gate=new CountDownLatch(1);
            var tasks=new ArrayList<Future<Result>>();
            for(int i=0;i<10;i++){
                var p=i%2==0?payment(a,b,20):payment(b,a,10);
                tasks.add(pool.submit(()->{gate.await();return send(p);}));
            }
            gate.countDown();
            for(var task:tasks)assertEquals("COMPLETED",task.get(40,TimeUnit.SECONDS).receipt().status());
        } finally {pool.shutdownNow();}
        assertEquals(x-50,getAccount(a).balancePaise);assertEquals(y+50,getAccount(b).balancePaise);
        assertEquals(entries+20,count("ledger_entries"));assertTrue(ledger.chain().verify().valid());
    }
    @Test void tamper(){
        assertTrue(ledger.chain().verify().valid());assertFalse(ledger.chain().simulate(false).valid());
        assertTrue(ledger.chain().simulate(true).valid());
    }
    @Test void fallback(){assertEquals("RULE_FALLBACK",send(payment(a,b,100)).receipt().scoringMode());}
    @Test void rejectInvalid(){
        assertThrows(Fault.class,()->send(payment(a,a,20)));
        assertThrows(Fault.class,()->send(payment(a,b,-1)));
        assertThrows(Fault.class,()->ledger.transfer(UUID.randomUUID(),payment(a,b,50),"owner-test"));
        ledger.jdbc().update("update accounts set status='FROZEN' where id=?",b);
        try {assertThrows(Fault.class,()->send(payment(a,b,50)));}
        finally {ledger.jdbc().update("update accounts set status='ACTIVE' where id=?",b);}
    }
    @Test void approveOnce(){
        UUID admin=ledger.jdbc().queryForObject("select id from users where role='ADMIN'",UUID.class);
        UUID id=ledger.jdbc().queryForObject("select id from transactions where status='FLAGGED_REVIEW' limit 1",UUID.class);
        long before=count("ledger_entries");
        ledger.decide(id,admin,"APPROVE");
        assertThrows(Fault.class,()->ledger.decide(id,admin,"APPROVE"));
        assertEquals(before+2,count("ledger_entries"));
    }
    @Test void simultaneousRetriesPostOnlyOnce() throws Exception {
        var pool=Executors.newFixedThreadPool(4);
        long before=getAccount(a).balancePaise;
        try {
            var gate=new CountDownLatch(1);
            var tasks=new ArrayList<Future<Result>>();
            for(int i=0;i<4;i++) tasks.add(pool.submit(()->{
                gate.await();
                return ledger.transfer(owner,payment(a,b,101),"retry-race");
            }));
            gate.countDown();
            var ids=new HashSet<UUID>();
            int originals=0;
            for(var task:tasks){
                Result result=task.get(30,TimeUnit.SECONDS);
                ids.add(result.receipt().id());
                if(!result.replay()) originals++;
            }
            assertEquals(1,ids.size());
            assertEquals(1,originals);
            assertEquals(before-101,getAccount(a).balancePaise);
            assertEquals(409,assertThrows(Fault.class,()->ledger.transfer(owner,payment(a,b,102),"retry-race")).code);
        } finally {pool.shutdownNow();}
    }

    @Test void blockedAndRejectedPaymentsNeverMoveFunds(){
        var admin=ledger.jdbc().queryForObject("select id from users where role='ADMIN'",UUID.class);
        long before=getAccount(a).balancePaise,entries=count("ledger_entries");
        var hold=new Payment(a,b,3000000,"Equipment","UPI","sim-review","Mumbai",false);
        var original=ledger.transfer(owner,hold,"held-payment").receipt();
        assertEquals("FLAGGED_REVIEW",original.status());
        ledger.decide(original.id(),admin,"REJECT");
        var replay=ledger.transfer(owner,hold,"held-payment");
        assertTrue(replay.replay());
        assertEquals(original,replay.receipt());
        assertEquals("BLOCKED",send(new Payment(a,b,3000000,"Camera","UPI","sim-new","Kolkata",true)).receipt().status());
        assertEquals(entries,count("ledger_entries"));
        assertEquals(before,getAccount(a).balancePaise);
        assertTrue(ledger.chain().verify().valid());
    }

    @Test void jwtAndCorsBoundaries() throws Exception {
        mvc.perform(get("/api/v1/accounts").header("Authorization","Bearer invalid"))
            .andExpect(status().isUnauthorized()).andExpect(jsonPath("$.status").value(401));
        mvc.perform(options("/api/v1/accounts").header("Origin","https://example.invalid")
            .header("Access-Control-Request-Method","GET")).andExpect(status().isForbidden());
        mvc.perform(options("/api/v1/transfers").header("Origin","http://localhost:5173")
            .header("Access-Control-Request-Method","POST").header("Access-Control-Request-Headers","Idempotency-Key"))
            .andExpect(status().isOk()).andExpect(header().string("Access-Control-Allow-Origin","http://localhost:5173"));
    }

    @Test void prodRejectsMissingSecret(){
        var env=new org.springframework.mock.env.MockEnvironment();
        env.setActiveProfiles("prod");
        assertThrows(IllegalStateException.class,()->new Application(null,env,false,null,null));
    }
}
