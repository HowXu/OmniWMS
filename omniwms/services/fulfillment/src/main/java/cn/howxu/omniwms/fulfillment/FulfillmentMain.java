package cn.howxu.omniwms.fulfillment;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.scheduling.annotation.EnableScheduling;

@SpringBootApplication
@EnableScheduling
public class FulfillmentMain {
    public static void main(String[] args) {
        SpringApplication.run(FulfillmentMain.class, args);
    }
}
