package ctu.project.duricare;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.scheduling.annotation.EnableScheduling;

@SpringBootApplication
@EnableScheduling
public class DuriCareApplication {

    public static void main(String[] args) {
        SpringApplication.run(DuriCareApplication.class, args);
    }

}
