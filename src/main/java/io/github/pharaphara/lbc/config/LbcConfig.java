package io.github.pharaphara.lbc.config;

import io.github.pharaphara.lbc.query.Query;
import io.github.pharaphara.lbc.store.Store;
import io.github.pharaphara.lbc.store.Threads;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/** The pieces that only need a directory to exist. */
@Configuration
public class LbcConfig {

    @Bean
    Store store(LbcProperties props) {
        return new Store(props.data());
    }

    @Bean
    Threads threads(LbcProperties props) {
        // Conversations sit beside the searches, never inside one: a conversation
        // outlives the search that found the ad.
        return new Threads(props.data());
    }

    @Bean
    Query query(LbcProperties props) {
        // Probing writes its findings next to the searches, never into the image.
        return new Query(props.data());
    }
}
