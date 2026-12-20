package com.nobitech.jansignal.venue.persistence;

import com.nobitech.jansignal.common.exception.BusinessConflictException;
import com.nobitech.jansignal.config.dynamodb.DynamoDbProperties;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Repository;
import software.amazon.awssdk.enhanced.dynamodb.TableSchema;
import software.amazon.awssdk.services.dynamodb.DynamoDbClient;
import software.amazon.awssdk.services.dynamodb.model.AttributeValue;
import software.amazon.awssdk.services.dynamodb.model.Put;
import software.amazon.awssdk.services.dynamodb.model.TransactWriteItem;
import software.amazon.awssdk.services.dynamodb.model.TransactWriteItemsRequest;
import software.amazon.awssdk.services.dynamodb.model.TransactionCanceledException;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

@Repository
@ConditionalOnProperty(prefix = "jansignal.dynamodb", name = "enabled", havingValue = "true")
public class VenueAdministrationTransactionRepository {

    private final DynamoDbClient dynamoDbClient;
    private final String tableName;
    private final TableSchema<VenueItem> venueSchema = TableSchema.fromBean(VenueItem.class);
    private final TableSchema<PublicVenueLookupItem> lookupSchema = TableSchema.fromBean(PublicVenueLookupItem.class);

    public VenueAdministrationTransactionRepository(DynamoDbClient dynamoDbClient, DynamoDbProperties properties) {
        this.dynamoDbClient = dynamoDbClient;
        this.tableName = properties.getTableName();
    }

    public void createVenueWithLookup(VenueItem venue, PublicVenueLookupItem lookup) {
        List<TransactWriteItem> items = List.of(
                TransactWriteItem.builder()
                        .put(Put.builder()
                                .tableName(tableName)
                                .item(venueSchema.itemToMap(venue, true))
                                .conditionExpression("attribute_not_exists(PK)")
                                .build())
                        .build(),
                TransactWriteItem.builder()
                        .put(Put.builder()
                                .tableName(tableName)
                                .item(lookupSchema.itemToMap(lookup, true))
                                .conditionExpression("attribute_not_exists(PK)")
                                .build())
                        .build());

        try {
            dynamoDbClient.transactWriteItems(TransactWriteItemsRequest.builder()
                    .transactItems(items)
                    .build());
        } catch (TransactionCanceledException ex) {
            throw new BusinessConflictException(
                    "Venue ID or public QR slug already exists: " + venue.getQrOrSlug());
        }
    }

    public void updateVenueAndLookup(VenueItem venue, long expectedRevision, PublicVenueLookupItem lookupOrNull) {
        List<TransactWriteItem> items = new ArrayList<>();
        items.add(TransactWriteItem.builder()
                .put(Put.builder()
                        .tableName(tableName)
                        .item(venueSchema.itemToMap(venue, true))
                        .conditionExpression("attribute_exists(PK) AND revision = :expectedRev")
                        .expressionAttributeValues(Map.of(
                                ":expectedRev", AttributeValue.fromN(String.valueOf(expectedRevision))))
                        .build())
                .build());

        if (lookupOrNull != null) {
            items.add(TransactWriteItem.builder()
                    .put(Put.builder()
                            .tableName(tableName)
                            .item(lookupSchema.itemToMap(lookupOrNull, true))
                            .conditionExpression("attribute_exists(PK)")
                            .build())
                    .build());
        }

        try {
            dynamoDbClient.transactWriteItems(TransactWriteItemsRequest.builder()
                    .transactItems(items)
                    .build());
        } catch (TransactionCanceledException ex) {
            throw new BusinessConflictException(
                    "Venue update conflicted with a concurrent modification: " + venue.getVenueId());
        }
    }
}
