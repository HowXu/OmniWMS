package cn.howxu.omniwms;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.scheduling.annotation.EnableScheduling;

@SpringBootApplication
@EnableScheduling
public class OmniWMSMain {

    public static void main(String[] args) {
        SpringApplication.run(OmniWMSMain.class, args);
    }

}
