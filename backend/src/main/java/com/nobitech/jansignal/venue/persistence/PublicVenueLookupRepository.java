package com.nobitech.jansignal.venue.persistence;

import com.nobitech.jansignal.common.persistence.DynamoDbKey;
import com.nobitech.jansignal.common.persistence.DynamoDbKeyFactory;
import com.nobitech.jansignal.config.dynamodb.DynamoDbProperties;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Repository;
import software.amazon.awssdk.enhanced.dynamodb.DynamoDbEnhancedClient;
import software.amazon.awssdk.enhanced.dynamodb.DynamoDbTable;
import software.amazon.awssdk.enhanced.dynamodb.Key;
import software.amazon.awssdk.enhanced.dynamodb.TableSchema;

import java.util.Optional;

@Repository
@ConditionalOnProperty(prefix = "jansignal.dynamodb", name = "enabled", havingValue = "true")
public class PublicVenueLookupRepository {

    private final DynamoDbTable<PublicVenueLookupItem> table;

    public PublicVenueLookupRepository(DynamoDbEnhancedClient enhancedClient, DynamoDbProperties properties) {
        this.table = enhancedClient.table(properties.getTableName(), TableSchema.fromBean(PublicVenueLookupItem.class));
    }

    public Optional<PublicVenueLookupItem> findByQrOrSlug(String qrOrSlug) {
        DynamoDbKey key = DynamoDbKeyFactory.publicVenueLookupKey(qrOrSlug);
        PublicVenueLookupItem item = table.getItem(r -> r
                .key(Key.builder().partitionValue(key.pk()).sortValue(key.sk()).build())
                .consistentRead(true));
        return Optional.ofNullable(item);
    }

    public void save(PublicVenueLookupItem item) {
        table.putItem(item);
    }
}
