package com.tomatolive.tracking;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.data.redis.connection.RedisConnectionFactory;
import org.springframework.data.redis.listener.ChannelTopic;
import org.springframework.data.redis.listener.RedisMessageListenerContainer;
import org.springframework.boot.context.properties.EnableConfigurationProperties;

@Configuration
@EnableConfigurationProperties(TrackingProperties.class)
public class TrackingConfiguration {
	@Bean
	RedisMessageListenerContainer trackingRedisMessageListenerContainer(
			RedisConnectionFactory connectionFactory,
			TrackingRedisAdapter trackingRedisAdapter) {
		RedisMessageListenerContainer container = new RedisMessageListenerContainer();
		container.setConnectionFactory(connectionFactory);
		container.addMessageListener(
				trackingRedisAdapter, new ChannelTopic(TrackingRedisAdapter.CHANNEL));
		return container;
	}
}
