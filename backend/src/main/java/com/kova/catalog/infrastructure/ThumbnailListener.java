package com.kova.catalog.infrastructure;

import com.kova.catalog.api.CatalogEvents;
import com.kova.catalog.application.ListingThumbnails;
import com.kova.shared.messaging.ConsumerQueues;
import com.kova.shared.messaging.ConsumerSupport;
import com.kova.shared.messaging.MessagingProperties;
import com.rabbitmq.client.Channel;
import java.io.IOException;
import java.util.UUID;
import org.springframework.amqp.core.Declarables;
import org.springframework.amqp.core.Message;
import org.springframework.amqp.core.TopicExchange;
import org.springframework.amqp.rabbit.annotation.RabbitListener;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Profile;

/** Worker: a photo was attached → make its thumbnail. One at a time, since a decoded photo is large. */
@Configuration(proxyBeanMethods = false)
@Profile("worker")
class ThumbnailListener {

    static final String CONSUMER = "catalog.thumbnails";

    private final ConsumerSupport consumers;
    private final ListingThumbnails thumbnails;

    ThumbnailListener(ConsumerSupport consumers, ListingThumbnails thumbnails) {
        this.consumers = consumers;
        this.thumbnails = thumbnails;
    }

    @Bean
    Declarables thumbnailQueues(TopicExchange kovaEventsExchange, MessagingProperties properties) {
        return ConsumerQueues.declare(CONSUMER, kovaEventsExchange, properties, CatalogEvents.PHOTO_ADDED);
    }

    @RabbitListener(queues = "kova." + CONSUMER, concurrency = "1")
    void onPhotoAdded(Message message, Channel channel) throws IOException {
        consumers.handle(CONSUMER, message, channel, envelope -> thumbnails.make(
                UUID.fromString(envelope.payload().get("imageId").asString()), envelope.payload().get("objectKey").asString()));
    }
}
