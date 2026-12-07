package pt.uminho.map.distribuicao;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.scheduling.annotation.EnableScheduling;

@SpringBootApplication
@EnableScheduling
public class DistribuicaoApplication {
    public static void main(String[] args) {
        SpringApplication.run(DistribuicaoApplication.class, args);
    }
}
