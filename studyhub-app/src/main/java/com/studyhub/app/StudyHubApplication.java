package com.studyhub.app;

import org.mybatis.spring.annotation.MapperScan;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.scheduling.annotation.EnableAsync;
import org.springframework.scheduling.annotation.EnableScheduling;

@SpringBootApplication(scanBasePackages = "com.studyhub")
@MapperScan("com.studyhub.infra.mapper")
@EnableAsync
@EnableScheduling
public class StudyHubApplication {

    public static void main(String[] args) {
        SpringApplication.run(StudyHubApplication.class, args);
    }
}
