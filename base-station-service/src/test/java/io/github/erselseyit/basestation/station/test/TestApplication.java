package io.github.erselseyit.basestation.station.test;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.boot.data.jpa.autoconfigure.DataJpaRepositoriesAutoConfiguration;
import org.springframework.boot.jdbc.autoconfigure.DataSourceAutoConfiguration;
import org.springframework.boot.hibernate.autoconfigure.HibernateJpaAutoConfiguration;
import org.springframework.context.annotation.ComponentScan;
import org.springframework.context.annotation.Import;

import io.github.erselseyit.basestation.common.security.ServiceCallSigner;
import io.github.erselseyit.basestation.station.client.MonitoringServiceClient;
import io.github.erselseyit.basestation.station.config.CircuitBreakerConfiguration;

@SpringBootApplication(exclude = {
        DataSourceAutoConfiguration.class,
        DataJpaRepositoriesAutoConfiguration.class,
        HibernateJpaAutoConfiguration.class
})
@ComponentScan(
        basePackages = {"io.github.erselseyit.basestation.station.client", "io.github.erselseyit.basestation.station.config"},
        useDefaultFilters = false
)
@Import({
        MonitoringServiceClient.class,
        CircuitBreakerConfiguration.class,
        ServiceCallSigner.class
})
public class TestApplication {
    public static void main(String[] args) {
        SpringApplication.run(TestApplication.class, args);
    }
}

