package com.tomatolive.tracking;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.dao.DataAccessException;
import org.springframework.data.redis.connection.Message;
import org.springframework.data.redis.connection.MessageListener;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Component;
import org.springframework.transaction.event.TransactionalEventListener;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.json.JsonMapper;

@Component
public class TrackingRedisAdapter implements MessageListener {
	public static final String CHANNEL = "tomato:tracking:events";
	private static final Logger log = LoggerFactory.getLogger(TrackingRedisAdapter.class);

	private final StringRedisTemplate redisTemplate;
	private final JsonMapper jsonMapper;
	private final OrderTrackingHub trackingHub;

	public TrackingRedisAdapter(
			StringRedisTemplate redisTemplate,
			JsonMapper jsonMapper,
			OrderTrackingHub trackingHub) {
		this.redisTemplate = redisTemplate;
		this.jsonMapper = jsonMapper;
		this.trackingHub = trackingHub;
	}

	@TransactionalEventListener(fallbackExecution = true)
	public void publishAfterCommit(TrackingEvent event) {
		try {
			redisTemplate.convertAndSend(CHANNEL, jsonMapper.writeValueAsString(event));
		} catch (JacksonException exception) {
			log.error("Could not serialize order tracking event {} for order {}.",
					event.event(), event.order_id(), exception);
		} catch (DataAccessException exception) {
			log.error("Could not publish order tracking event {} for order {}.",
					event.event(), event.order_id(), exception);
		}
	}

	@Override
	public void onMessage(Message message, byte[] pattern) {
		try {
			TrackingEvent event = jsonMapper.readValue(message.getBody(), TrackingEvent.class);
			trackingHub.publish(event);
		} catch (JacksonException exception) {
			log.error("Could not deserialize an order tracking Redis message.", exception);
		}
	}
}
