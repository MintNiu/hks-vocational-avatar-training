package com.xihack.vocational;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.boot.context.properties.ConfigurationPropertiesScan;

/**
 * 职业数字人 AI 实训平台启动类。
 */
@SpringBootApplication
@ConfigurationPropertiesScan
public class VocationalAvatarTrainingApplication {

    /**
     * 启动 Spring Boot 应用。
     *
     * @param args 启动参数
     */
    public static void main(String[] args) {
        SpringApplication.run(VocationalAvatarTrainingApplication.class, args);
    }
}
