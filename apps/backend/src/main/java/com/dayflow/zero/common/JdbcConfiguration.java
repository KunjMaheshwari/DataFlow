package com.dayflow.zero.common;

import java.nio.file.Path;
import javax.sql.DataSource;
import org.springframework.beans.factory.config.BeanFactoryPostProcessor;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Primary;
import org.springframework.core.env.Environment;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.simple.JdbcClient;

@Configuration
public class JdbcConfiguration {

    /**
     * Runs before any DataSource or Flyway bean is instantiated, ensuring DAYFLOW_DATA_DIR
     * and its subdirectories exist with restrictive permissions even when overridden dynamically.
     */
    @Bean
    public static BeanFactoryPostProcessor dataDirectoryBootstrapPostProcessor(Environment environment) {
        return beanFactory -> {
            String configured = environment.getProperty("dayflow.data-dir");
            Path root = (configured != null && !configured.isBlank())
                    ? Path.of(configured)
                    : DataDirectoryEnvironmentPostProcessor.resolveDefaultDataDir();
            DataDirectoryEnvironmentPostProcessor.initializeDataDirectory(root);
        };
    }

    @Bean
    @Primary
    public JdbcTemplate jdbcTemplate(DataSource dataSource) {
        JdbcTemplate template = new JdbcTemplate(dataSource);
        template.setExceptionTranslator(new SqliteExceptionTranslator());
        return template;
    }

    @Bean
    @Primary
    public JdbcClient jdbcClient(JdbcTemplate jdbcTemplate) {
        return JdbcClient.create(jdbcTemplate);
    }
}
