package com.ragapi.config;

import com.ragapi.entity.User;
import org.springframework.boot.ApplicationRunner;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.data.domain.Sort;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.data.mongodb.core.index.Index;

@Configuration
public class GoogleSubjectIndexConfig {
    @Bean
    ApplicationRunner ensureGoogleSubjectUnique(MongoTemplate mongoTemplate) {
        return args -> mongoTemplate.indexOps(User.class).ensureIndex(
                new Index().on("googleSubject", Sort.Direction.ASC).unique().sparse());
    }
}
