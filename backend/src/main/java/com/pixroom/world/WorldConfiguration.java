package com.pixroom.world;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.boot.autoconfigure.condition.ConditionalOnMissingBean;
import java.time.Clock;
@Configuration
public class WorldConfiguration {
    @Bean @ConditionalOnMissingBean(Clock.class) public Clock worldClock(){return Clock.systemUTC();}
}
