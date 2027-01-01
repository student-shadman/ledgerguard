package in.ledgerguard;

import com.fasterxml.jackson.databind.ObjectMapper;
import java.net.*;
import java.net.http.*;
import java.time.*;
import java.util.*;
import java.util.concurrent.TimeUnit;
import org.springframework.stereotype.Component;
import org.springframework.beans.factory.annotation.Value;

@Component
class Risk {
    private final HttpClient http=HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(2)).build();
    private final ObjectMapper json;
    private final String url;
    Risk(ObjectMapper json,@Value("${fraud}") String url){ this.json=json; this.url=url; }

    record Signals(long amount_paise,long user_avg_amount_paise,int tx_count_last_10m,int hour_of_day,
                   boolean is_new_device,boolean is_new_city,long account_age_days,String channel){}
    record Score(int score,List<String> reasons,String mode){
        String status(){return score>=70?"BLOCKED":score>=40?"FLAGGED_REVIEW":"COMPLETED";}
    }
    boolean live(){
        try {
            var req=HttpRequest.newBuilder(URI.create(url+"/health")).GET().build();
            return json.readTree(send(req)).path("model_loaded").asBoolean();
        } catch(Exception e){return false;}
    }
    String send(HttpRequest request) throws Exception {
        var task=http.sendAsync(request,HttpResponse.BodyHandlers.ofString());
        try {
            var response=task.get(2500,TimeUnit.MILLISECONDS);
            if(response.statusCode()!=200) throw new java.io.IOException();
            return response.body();
        } finally {task.cancel(true);}
    }
    Score score(Signals p){
        try {
            var req=HttpRequest.newBuilder(URI.create(url+"/score")).header("Content-Type","application/json")
                .POST(HttpRequest.BodyPublishers.ofString(json.writeValueAsString(p))).build();
            var result=json.readTree(send(req));
            int n=result.path("risk_score").asInt(-1);
            var reasons=result.path("reasons");
            if(n>=0 && n<=100 && reasons.isArray() && reasons.size()>0 && reasons.size()<=4)
                return new Score(n,List.of(json.treeToValue(reasons,String[].class)),"ML_MODEL");
        } catch(Exception ignored){ /* Cold starts use the same decision thresholds. */ }
        int n=0;
        var reasons=new ArrayList<String>();
        if(p.amount_paise>=2500000 || p.amount_paise>=5*p.user_avg_amount_paise){n+=25; reasons.add("Large transfer");}
        if(p.is_new_device){n+=20; reasons.add("Unfamiliar device");}
        if(p.hour_of_day<5){n+=10; reasons.add("Late-night activity");}
        if(p.is_new_city){n+=20; reasons.add("New city");}
        if(p.tx_count_last_10m>=4){n+=25; reasons.add("Rapid payments");}
        if(reasons.isEmpty()) reasons.add("Usual payment pattern");
        return new Score(Math.min(n,100),reasons.stream().limit(4).toList(),"RULE_FALLBACK");
    }
}
