package com.studyhub.domain.event;

/**
 * Port for publishing domain events to internal bus or external MQ (Redis Stream / RabbitMQ / Kafka).
 */
public interface DomainEventPublisher {

    void publish(Object event);
}
