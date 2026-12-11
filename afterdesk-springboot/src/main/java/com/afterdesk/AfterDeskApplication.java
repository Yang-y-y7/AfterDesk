package com.afterdesk;

import org.mybatis.spring.annotation.MapperScan;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.scheduling.annotation.EnableAsync;
import org.springframework.scheduling.annotation.EnableScheduling;

@EnableAsync
@EnableScheduling
@MapperScan("com.afterdesk.**.mapper")
@SpringBootApplication
public class AfterDeskApplication {
    public static void main(String[] args) {
        SpringApplication.run(AfterDeskApplication.class, args);
    }
}