package pt.uminho.map.exportador;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.scheduling.annotation.EnableScheduling;

@SpringBootApplication
@EnableScheduling
public class ExportadorApplication {
    public static void main(String[] args) {
        SpringApplication.run(ExportadorApplication.class, args);
    }
}