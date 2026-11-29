package io.github.parkwoong.dualpool.config;

import com.zaxxer.hikari.HikariDataSource;
import io.github.parkwoong.dualpool.mapper.audit.AuditMapper;
import io.github.parkwoong.dualpool.mapper.business.ItemMapper;
import org.apache.ibatis.session.SqlSessionFactory;
import org.mybatis.spring.SqlSessionFactoryBean;
import org.mybatis.spring.annotation.MapperScan;
import org.mybatis.spring.annotation.MapperScans;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Primary;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;

import javax.sql.DataSource;

@Configuration
@MapperScans({
    @MapperScan(basePackageClasses = ItemMapper.class, sqlSessionFactoryRef = "businessSqlSessionFactory"),
    @MapperScan(basePackageClasses = AuditMapper.class, sqlSessionFactoryRef = "auditSqlSessionFactory")
})
public class DatabaseConfig {
    @Bean
    @Primary
    @ConfigurationProperties("sample.datasource.business")
    public HikariDataSource businessDataSource() {
        return new HikariDataSource();
    }

    @Bean
    @ConditionalOnProperty(name = "sample.pool.mode", havingValue = "split", matchIfMissing = true)
    @ConfigurationProperties("sample.datasource.audit")
    public HikariDataSource auditDataSource() {
        return new HikariDataSource();
    }

    @Bean("auditDataSource")
    @ConditionalOnProperty(name = "sample.pool.mode", havingValue = "shared")
    public HikariDataSource sharedAuditDataSource(
            @Qualifier("businessDataSource") HikariDataSource businessDataSource) {
        return businessDataSource;
    }

    @Bean
    @Primary
    public SqlSessionFactory businessSqlSessionFactory(
            @Qualifier("businessDataSource") DataSource businessDataSource) throws Exception {
        SqlSessionFactoryBean factory = new SqlSessionFactoryBean();
        factory.setDataSource(businessDataSource);
        return factory.getObject();
    }

    @Bean
    public SqlSessionFactory auditSqlSessionFactory(
            @Qualifier("auditDataSource") HikariDataSource auditDataSource) throws Exception {
        SqlSessionFactoryBean factory = new SqlSessionFactoryBean();
        factory.setDataSource(auditDataSource);
        return factory.getObject();
    }
}
