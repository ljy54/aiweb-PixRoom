package com.pixroom;

import org.mybatis.spring.annotation.MapperScan;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.boot.context.properties.ConfigurationPropertiesScan;

@SpringBootApplication
@ConfigurationPropertiesScan
@MapperScan("com.pixroom.**.mapper")
public class PixRoomApplication {

    public static void main(String[] args) {
        SpringApplication.run(PixRoomApplication.class, args);
    }
}