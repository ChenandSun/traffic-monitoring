package org.dromara.traffic;

import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Configuration;
import org.springframework.scheduling.annotation.EnableScheduling;

@org.springframework.context.annotation.Profile("traffic")
@Configuration(proxyBeanMethods = false)
@EnableScheduling
@EnableConfigurationProperties(TrafficProperties.class)
public class TrafficSettings {
}
