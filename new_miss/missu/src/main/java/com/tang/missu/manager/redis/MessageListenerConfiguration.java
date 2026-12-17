package com.tang.missu.manager.redis;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.data.redis.connection.RedisConnectionFactory;
import org.springframework.data.redis.listener.PatternTopic;
import org.springframework.data.redis.listener.RedisMessageListenerContainer;
import org.springframework.data.redis.listener.Topic;

// springboot和redis之间的连接
//@Configuration
public class MessageListenerConfiguration {

    @Value("${spring.redis.listen-pattern}")
    private String pattern;

    @Autowired
    private TopicMessageListenner topicMessageListenner;

    @Bean
    public RedisMessageListenerContainer listenerContainer(RedisConnectionFactory redisConnection){
        RedisMessageListenerContainer container = new RedisMessageListenerContainer();
        container.setConnectionFactory(redisConnection);
        Topic topic = new PatternTopic(this.pattern);

        container.addMessageListener(topicMessageListenner,topic);
        return container;
    }
}
