package org.transport.event;
import java.time.Duration;
import java.util.UUID;
import java.util.concurrent.TimeUnit;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.amqp.core.*;
import org.springframework.amqp.rabbit.annotation.RabbitListener;
import org.springframework.amqp.rabbit.connection.CorrelationData;
import org.springframework.amqp.rabbit.core.RabbitTemplate;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.*;
import org.springframework.http.MediaType;
import org.springframework.http.client.JdkClientHttpRequestFactory;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.client.RestClient;

@Service @RequiredArgsConstructor @Slf4j
public class ManifestJobs {
    private final JdbcTemplate jdbc;
    private final RabbitTemplate rabbit;
    private final tools.jackson.databind.json.JsonMapper json;
    @Value("${app.function.url}") private String functionUrl;
    @Value("${app.service-token}") private String serviceToken;
    @Scheduled(fixedDelay=2000) @Transactional public void dispatch() {
        var rows=jdbc.queryForList("select id from manifest_jobs where published_at is null order by created_at limit 20 for update skip locked");
        for(var row:rows) {
            try {
                var correlation=new CorrelationData(row.get("id").toString());
                rabbit.convertAndSend("transport.jobs","manifest.generate",row.get("id").toString(),correlation);
                var confirm=correlation.getFuture().get(10,TimeUnit.SECONDS);
                if(!confirm.ack() || correlation.getReturned()!=null) throw new IllegalStateException("Job not routed");
                jdbc.update("update manifest_jobs set published_at=now() where id=?",row.get("id"));
            } catch(Exception e) {
                if(e instanceof InterruptedException)Thread.currentThread().interrupt();
                log.warn("Manifest job {} retained for dispatch",row.get("id")); break;
            }
        }
    }
    @RabbitListener(queues="transport.manifest") @Transactional
    public void generate(String id) {
        UUID job=UUID.fromString(id);
        var rows=jdbc.queryForList("select * from manifest_jobs where id=? for update",job);
        if(rows.isEmpty() || "COMPLETED".equals(rows.getFirst().get("status")))return;
        var factory=new JdkClientHttpRequestFactory();factory.setReadTimeout(Duration.ofSeconds(15));
        String result=RestClient.builder().requestFactory(factory).baseUrl(functionUrl).build().post().uri("/")
            .header("X-Service-Token",serviceToken).contentType(MediaType.APPLICATION_JSON)
            .body(rows.getFirst().get("payload").toString()).retrieve().body(String.class);
        if(result==null)throw new IllegalStateException("Function returned no result");
        var summary=json.readTree(result);
        if(!summary.has("jobId") || !id.equals(summary.get("jobId").asText())
                || !summary.has("passengerSeats") || !summary.has("cargoWeightKg"))
            throw new IllegalStateException("Function returned an invalid manifest contract");
        jdbc.update("update manifest_jobs set status='COMPLETED',result=?,completed_at=now() where id=?",result,job);
        log.info("Manifest job {} completed",job);
    }
    @RabbitListener(queues="transport.manifest.dead") @Transactional
    public void failed(String id) {
        jdbc.update("update manifest_jobs set status='FAILED' where id=? and status<>'COMPLETED'",UUID.fromString(id));
        log.error("Manifest job {} exhausted delivery retries",id);
    }
    @Configuration static class Topology {
        @Bean Declarables manifestTopology() {
            DirectExchange work=new DirectExchange("transport.jobs",true,false);
            DirectExchange dead=new DirectExchange("transport.jobs.dead",true,false);
            Queue queue=QueueBuilder.durable("transport.manifest").deadLetterExchange("transport.jobs.dead").deadLetterRoutingKey("manifest.failed").build();
            Queue dlq=QueueBuilder.durable("transport.manifest.dead").build();
            return new Declarables(work,dead,queue,dlq,BindingBuilder.bind(queue).to(work).with("manifest.generate"),BindingBuilder.bind(dlq).to(dead).with("manifest.failed"));
        }
    }
}
