package com.nobitech.jansignal.announcement.persistence;

import com.nobitech.jansignal.audit.persistence.AuditEventItem;
import com.nobitech.jansignal.common.exception.BusinessConflictException;
import com.nobitech.jansignal.common.persistence.DynamoDbKey;
import com.nobitech.jansignal.common.persistence.DynamoDbKeyFactory;
import com.nobitech.jansignal.common.persistence.IdempotencyItem;
import com.nobitech.jansignal.common.persistence.IdempotencyRepository;
import com.nobitech.jansignal.common.persistence.SubjectReferenceEmbeddable;
import com.nobitech.jansignal.config.dynamodb.DynamoDbProperties;
import com.nobitech.jansignal.publication.persistence.CurrentPublicationItem;
import com.nobitech.jansignal.reconciliation.persistence.ReconciliationRecordItem;
import com.nobitech.jansignal.reconciliation.persistence.SubjectLockItem;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Repository;
import software.amazon.awssdk.enhanced.dynamodb.TableSchema;
import software.amazon.awssdk.services.dynamodb.DynamoDbClient;
import software.amazon.awssdk.services.dynamodb.model.AttributeValue;
import software.amazon.awssdk.services.dynamodb.model.ConditionCheck;
import software.amazon.awssdk.services.dynamodb.model.Delete;
import software.amazon.awssdk.services.dynamodb.model.Put;
import software.amazon.awssdk.services.dynamodb.model.TransactWriteItem;
import software.amazon.awssdk.services.dynamodb.model.TransactWriteItemsRequest;
import software.amazon.awssdk.services.dynamodb.model.TransactionCanceledException;
import software.amazon.awssdk.services.dynamodb.model.Update;

import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

@Repository
@ConditionalOnProperty(prefix = "jansignal.dynamodb", name = "enabled", havingValue = "true")
public class AnnouncementTransactionRepository {

        private static final Duration IDEMPOTENCY_TTL = Duration.ofHours(24);

        private final DynamoDbClient dynamoDbClient;
        private final String tableName;
        private final IdempotencyRepository idempotencyRepository;

        private final TableSchema<AnnouncementItem> metaSchema = TableSchema.fromBean(AnnouncementItem.class);
        private final TableSchema<AnnouncementVersionItem> versionSchema = TableSchema
                        .fromBean(AnnouncementVersionItem.class);
        private final TableSchema<CurrentPublicationItem> currentSchema = TableSchema
                        .fromBean(CurrentPublicationItem.class);
        private final TableSchema<SubjectLockItem> lockSchema = TableSchema.fromBean(SubjectLockItem.class);
        private final TableSchema<AuditEventItem> auditSchema = TableSchema.fromBean(AuditEventItem.class);
        private final TableSchema<IdempotencyItem> idemSchema = TableSchema.fromBean(IdempotencyItem.class);

        public AnnouncementTransactionRepository(
                        DynamoDbClient dynamoDbClient,
                        DynamoDbProperties properties,
                        IdempotencyRepository idempotencyRepository) {
                this.dynamoDbClient = dynamoDbClient;
                this.tableName = properties.getTableName();
                this.idempotencyRepository = idempotencyRepository;
        }

        public record ActorContext(String issuer, String subject, long membershipRevision, String requiredRole) {
        }

        public record TxResult(String announcementId, int versionNumber, long revision, boolean idempotentReplay) {
        }

        public TxResult createInitialDraft(
                        String tenantId, String venueId, String announcementId, String domainType,
                        String category, SubjectReferenceEmbeddable subjectRef,
                        String title, String message, String location, String scheduledTime, String requiredAction,
                        String priority, String language, Map<String, String> domainAttributes, Instant expiresAt,
                        ActorContext actor, String idempotencyKey, String requestHash, Instant now) {

                Optional<TxResult> replay = checkIdempotency(tenantId, venueId, "CREATE_DRAFT", actor, idempotencyKey,
                                requestHash, now, announcementId, 1, 1L);
                if (replay.isPresent()) {
                        return replay.get();
                }

                DynamoDbKey metaKey = DynamoDbKeyFactory.announcementMetaKey(tenantId, venueId, announcementId);
                AnnouncementItem meta = new AnnouncementItem();
                meta.setPk(metaKey.pk());
                meta.setSk(metaKey.sk());
                meta.setAnnouncementId(announcementId);
                meta.setTenantId(tenantId);
                meta.setVenueId(venueId);
                meta.setDomainType(domainType);
                meta.setCategory(category);
                meta.setSubjectReference(subjectRef);
                meta.setLatestCreatedVersion(1);
                meta.setLatestVerifiedVersion(0);
                meta.setCurrentlyPublishedVersion(0);
                meta.setAggregateRevision(1L);
                meta.setPublicationSequence(0L);
                meta.setCreatedBy(actor.subject());
                meta.setCreatedAt(now);
                meta.setUpdatedAt(now);

                DynamoDbKey verKey = DynamoDbKeyFactory.announcementVersionKey(tenantId, venueId, announcementId, 1);
                AnnouncementVersionItem ver = new AnnouncementVersionItem();
                ver.setPk(verKey.pk());
                ver.setSk(verKey.sk());
                ver.setAnnouncementId(announcementId);
                ver.setVersionNumber(1);
                ver.setTenantId(tenantId);
                ver.setVenueId(venueId);
                ver.setTitle(title);
                ver.setMessage(message);
                ver.setLocation(location);
                ver.setScheduledTime(scheduledTime);
                ver.setRequiredAction(requiredAction);
                ver.setCategory(category);
                ver.setPriority(priority);
                ver.setLanguage(language);
                ver.setDomainAttributes(domainAttributes);
                ver.setVerificationStatus("DRAFT");
                ver.setPublicationStatus("NOT_PUBLISHED");
                ver.setDraftRevision(1L);
                ver.setExpiresAt(expiresAt);
                ver.setCreatedBy(actor.subject());
                ver.setCreatedAt(now);

                List<TransactWriteItem> items = new ArrayList<>();
                addAuthChecks(items, tenantId, venueId, actor);
                items.add(putNew(metaSchema.itemToMap(meta, true)));
                items.add(putNew(versionSchema.itemToMap(ver, true)));
                items.add(putAudit(tenantId, venueId, announcementId, 1, "DRAFT_CREATED", actor.subject(), null, now));
                items.add(putIdempotency(tenantId, venueId, "CREATE_DRAFT", actor, idempotencyKey, requestHash,
                                announcementId, 201, now));

                executeTransaction(items);
                return new TxResult(announcementId, 1, 1L, false);
        }

        public TxResult editDraft(
                        String tenantId, String venueId, String announcementId, int versionNumber,
                        long expectedDraftRevision,
                        String title, String message, String location, String scheduledTime, String requiredAction,
                        String priority, Map<String, String> domainAttributes, Instant expiresAt,
                        ActorContext actor, String idempotencyKey, String requestHash, Instant now) {

                Optional<TxResult> replay = checkIdempotency(tenantId, venueId, "EDIT_DRAFT", actor, idempotencyKey,
                                requestHash, now, announcementId, versionNumber, expectedDraftRevision + 1);
                if (replay.isPresent()) {
                        return replay.get();
                }

                DynamoDbKey verKey = DynamoDbKeyFactory.announcementVersionKey(tenantId, venueId, announcementId,
                                versionNumber);
                List<TransactWriteItem> items = new ArrayList<>();
                addAuthChecks(items, tenantId, venueId, actor);
                items.add(TransactWriteItem.builder().update(Update.builder()
                                .tableName(tableName)
                                .key(keyMap(verKey))
                                .updateExpression(
                                                "SET title = :title, message = :msg, #loc = :loc, scheduledTime = :st, requiredAction = :ra, priority = :pri, expiresAt = :exp, draftRevision = draftRevision + :one")
                                .conditionExpression("verificationStatus = :draft AND draftRevision = :expRev")
                                .expressionAttributeNames(Map.of("#loc", "location"))
                                .expressionAttributeValues(Map.of(
                                                ":title", AttributeValue.fromS(title),
                                                ":msg", AttributeValue.fromS(message),
                                                ":loc",
                                                location != null ? AttributeValue.fromS(location)
                                                                : AttributeValue.fromNul(true),
                                                ":st",
                                                scheduledTime != null ? AttributeValue.fromS(scheduledTime)
                                                                : AttributeValue.fromNul(true),
                                                ":ra",
                                                requiredAction != null ? AttributeValue.fromS(requiredAction)
                                                                : AttributeValue.fromNul(true),
                                                ":pri", AttributeValue.fromS(priority),
                                                ":exp",
                                                AttributeValue.fromS(DynamoDbKeyFactory.formatUtcTimestamp(expiresAt)),
                                                ":one", AttributeValue.fromN("1"),
                                                ":draft", AttributeValue.fromS("DRAFT"),
                                                ":expRev", AttributeValue.fromN(String.valueOf(expectedDraftRevision))))
                                .build()).build());
                items.add(putAudit(tenantId, venueId, announcementId, versionNumber, "DRAFT_UPDATED", actor.subject(),
                                null, now));
                items.add(putIdempotency(tenantId, venueId, "EDIT_DRAFT", actor, idempotencyKey, requestHash,
                                announcementId, 200, now));

                executeTransaction(items);
                return new TxResult(announcementId, versionNumber, expectedDraftRevision + 1, false);
        }

        public TxResult allocateVersion(
                        String tenantId, String venueId, String announcementId, int nextVersionNumber,
                        long expectedAggregateRevision,
                        String title, String message, String location, String scheduledTime, String requiredAction,
                        String category, String priority, String language, Map<String, String> domainAttributes,
                        Instant expiresAt,
                        ActorContext actor, String idempotencyKey, String requestHash, Instant now) {

                if (nextVersionNumber < 2 || nextVersionNumber > 999_999) {
                        throw new BusinessConflictException("Version number out of bounds: " + nextVersionNumber);
                }
                Optional<TxResult> replay = checkIdempotency(tenantId, venueId, "ALLOC_VERSION", actor, idempotencyKey,
                                requestHash, now, announcementId, nextVersionNumber, expectedAggregateRevision + 1);
                if (replay.isPresent()) {
                        return replay.get();
                }

                DynamoDbKey metaKey = DynamoDbKeyFactory.announcementMetaKey(tenantId, venueId, announcementId);
                DynamoDbKey verKey = DynamoDbKeyFactory.announcementVersionKey(tenantId, venueId, announcementId,
                                nextVersionNumber);

                AnnouncementVersionItem ver = new AnnouncementVersionItem();
                ver.setPk(verKey.pk());
                ver.setSk(verKey.sk());
                ver.setAnnouncementId(announcementId);
                ver.setVersionNumber(nextVersionNumber);
                ver.setTenantId(tenantId);
                ver.setVenueId(venueId);
                ver.setTitle(title);
                ver.setMessage(message);
                ver.setLocation(location);
                ver.setScheduledTime(scheduledTime);
                ver.setRequiredAction(requiredAction);
                ver.setCategory(category);
                ver.setPriority(priority);
                ver.setLanguage(language);
                ver.setDomainAttributes(domainAttributes);
                ver.setVerificationStatus("DRAFT");
                ver.setPublicationStatus("NOT_PUBLISHED");
                ver.setDraftRevision(1L);
                ver.setExpiresAt(expiresAt);
                ver.setCreatedBy(actor.subject());
                ver.setCreatedAt(now);

                List<TransactWriteItem> items = new ArrayList<>();
                addAuthChecks(items, tenantId, venueId, actor);
                items.add(TransactWriteItem.builder().update(Update.builder()
                                .tableName(tableName)
                                .key(keyMap(metaKey))
                                .updateExpression(
                                                "SET latestCreatedVersion = :nextVer, aggregateRevision = aggregateRevision + :one, updatedAt = :now")
                                .conditionExpression("aggregateRevision = :expRev AND latestCreatedVersion = :prevVer")
                                .expressionAttributeValues(Map.of(
                                                ":nextVer", AttributeValue.fromN(String.valueOf(nextVersionNumber)),
                                                ":one", AttributeValue.fromN("1"),
                                                ":now",
                                                AttributeValue.fromS(DynamoDbKeyFactory.formatUtcTimestamp(now)),
                                                ":expRev",
                                                AttributeValue.fromN(String.valueOf(expectedAggregateRevision)),
                                                ":prevVer",
                                                AttributeValue.fromN(String.valueOf(nextVersionNumber - 1))))
                                .build()).build());
                items.add(putNew(versionSchema.itemToMap(ver, true)));
                items.add(putAudit(tenantId, venueId, announcementId, nextVersionNumber, "CORRECTION_SUBMITTED",
                                actor.subject(), null, now));
                items.add(putIdempotency(tenantId, venueId, "ALLOC_VERSION", actor, idempotencyKey, requestHash,
                                announcementId, 201, now));

                executeTransaction(items);
                return new TxResult(announcementId, nextVersionNumber, expectedAggregateRevision + 1, false);
        }

        public TxResult submitForVerification(
                        String tenantId, String venueId, String announcementId, int versionNumber,
                        long expectedDraftRevision, String contentFingerprint,
                        ActorContext actor, String idempotencyKey, String requestHash, Instant now) {

                Optional<TxResult> replay = checkIdempotency(tenantId, venueId, "SUBMIT", actor, idempotencyKey,
                                requestHash, now, announcementId, versionNumber, expectedDraftRevision);
                if (replay.isPresent()) {
                        return replay.get();
                }

                DynamoDbKey verKey = DynamoDbKeyFactory.announcementVersionKey(tenantId, venueId, announcementId,
                                versionNumber);
                String gsi1Pk = "VERIFYQ#" + DynamoDbKeyFactory.normalizeLowerId(tenantId, "tenantId", 36) + "#"
                                + DynamoDbKeyFactory.normalizeLowerId(venueId, "venueId", 36);
                String gsi1Sk = DynamoDbKeyFactory.formatUtcTimestamp(now) + "#" + announcementId + "#"
                                + DynamoDbKeyFactory.formatVersion(versionNumber);

                List<TransactWriteItem> items = new ArrayList<>();
                addAuthChecks(items, tenantId, venueId, actor);
                items.add(TransactWriteItem.builder().update(Update.builder()
                                .tableName(tableName)
                                .key(keyMap(verKey))
                                .updateExpression(
                                                "SET verificationStatus = :pending, contentFingerprint = :fp, GSI1PK = :g1pk, GSI1SK = :g1sk")
                                .conditionExpression("verificationStatus = :draft AND draftRevision = :expRev")
                                .expressionAttributeValues(Map.of(
                                                ":pending", AttributeValue.fromS("PENDING_VERIFICATION"),
                                                ":fp", AttributeValue.fromS(contentFingerprint),
                                                ":g1pk", AttributeValue.fromS(gsi1Pk),
                                                ":g1sk", AttributeValue.fromS(gsi1Sk),
                                                ":draft", AttributeValue.fromS("DRAFT"),
                                                ":expRev", AttributeValue.fromN(String.valueOf(expectedDraftRevision))))
                                .build()).build());
                items.add(putAudit(tenantId, venueId, announcementId, versionNumber, "SUBMITTED_FOR_VERIFICATION",
                                actor.subject(), null, now));
                items.add(putIdempotency(tenantId, venueId, "SUBMIT", actor, idempotencyKey, requestHash,
                                announcementId, 200, now));

                executeTransaction(items);
                return new TxResult(announcementId, versionNumber, expectedDraftRevision, false);
        }

        public TxResult verifyVersion(
                        String tenantId, String venueId, String announcementId, int versionNumber,
                        String expectedContentFingerprint,
                        ActorContext actor, String idempotencyKey, String requestHash, Instant now) {

                Optional<TxResult> replay = checkIdempotency(tenantId, venueId, "VERIFY", actor, idempotencyKey,
                                requestHash, now, announcementId, versionNumber, 0L);
                if (replay.isPresent()) {
                        return replay.get();
                }

                DynamoDbKey verKey = DynamoDbKeyFactory.announcementVersionKey(tenantId, venueId, announcementId,
                                versionNumber);
                List<TransactWriteItem> items = new ArrayList<>();
                addAuthChecks(items, tenantId, venueId, actor);
                items.add(TransactWriteItem.builder().update(Update.builder()
                                .tableName(tableName)
                                .key(keyMap(verKey))
                                .updateExpression(
                                                "SET verificationStatus = :verified, verifiedBy = :vby, verifiedAt = :vat REMOVE GSI1PK, GSI1SK")
                                .conditionExpression("verificationStatus = :pending AND contentFingerprint = :fp")
                                .expressionAttributeValues(Map.of(
                                                ":verified", AttributeValue.fromS("VERIFIED"),
                                                ":vby", AttributeValue.fromS(actor.subject()),
                                                ":vat",
                                                AttributeValue.fromS(DynamoDbKeyFactory.formatUtcTimestamp(now)),
                                                ":pending", AttributeValue.fromS("PENDING_VERIFICATION"),
                                                ":fp", AttributeValue.fromS(expectedContentFingerprint)))
                                .build()).build());
                items.add(putAudit(tenantId, venueId, announcementId, versionNumber, "VERSION_VERIFIED",
                                actor.subject(), null, now));
                items.add(putIdempotency(tenantId, venueId, "VERIFY", actor, idempotencyKey, requestHash,
                                announcementId, 200, now));
                items.add(putReconciliationWork(tenantId, venueId, announcementId, versionNumber,
                                expectedContentFingerprint, now));

                executeTransaction(items);
                return new TxResult(announcementId, versionNumber, 0L, false);
        }

        private TransactWriteItem putReconciliationWork(
                        String tenantId, String venueId, String announcementId, int versionNumber,
                        String contentFingerprint, Instant now) {
                String workType = "RECONCILE_VERIFIED_VERSION";
                String workId = DynamoDbKeyFactory.reconciliationWorkId(
                                tenantId, venueId, announcementId, versionNumber, contentFingerprint, workType);
                DynamoDbKey workKey = DynamoDbKeyFactory.reconciliationWorkKey(tenantId, venueId, workId);
                String ts = DynamoDbKeyFactory.formatUtcTimestamp(now);
                Map<String, AttributeValue> item = new java.util.HashMap<>();
                item.put("PK", AttributeValue.fromS(workKey.pk()));
                item.put("SK", AttributeValue.fromS(workKey.sk()));
                item.put("GSI1PK", AttributeValue.fromS("RECONWORK#DUE"));
                item.put("GSI1SK", AttributeValue.fromS(ts + "#" + workId));
                item.put("workId", AttributeValue.fromS(workId));
                item.put("tenantId", AttributeValue.fromS(tenantId));
                item.put("venueId", AttributeValue.fromS(venueId));
                item.put("announcementId", AttributeValue.fromS(announcementId));
                item.put("versionNumber", AttributeValue.fromN(String.valueOf(versionNumber)));
                item.put("contentFingerprint", AttributeValue.fromS(contentFingerprint));
                item.put("workType", AttributeValue.fromS(workType));
                item.put("status", AttributeValue.fromS("PENDING"));
                item.put("attemptCount", AttributeValue.fromN("0"));
                item.put("workRevision", AttributeValue.fromN("1"));
                item.put("createdAt", AttributeValue.fromS(ts));
                item.put("updatedAt", AttributeValue.fromS(ts));
                return TransactWriteItem.builder().put(Put.builder()
                                .tableName(tableName)
                                .item(item)
                                .conditionExpression("attribute_not_exists(PK)")
                                .build()).build();
        }

        public TxResult rejectVersion(
                        String tenantId, String venueId, String announcementId, int versionNumber, String reason,
                        ActorContext actor, String idempotencyKey, String requestHash, Instant now) {

                Optional<TxResult> replay = checkIdempotency(tenantId, venueId, "REJECT", actor, idempotencyKey,
                                requestHash, now, announcementId, versionNumber, 0L);
                if (replay.isPresent()) {
                        return replay.get();
                }

                DynamoDbKey verKey = DynamoDbKeyFactory.announcementVersionKey(tenantId, venueId, announcementId,
                                versionNumber);
                List<TransactWriteItem> items = new ArrayList<>();
                addAuthChecks(items, tenantId, venueId, actor);
                items.add(TransactWriteItem.builder().update(Update.builder()
                                .tableName(tableName)
                                .key(keyMap(verKey))
                                .updateExpression(
                                                "SET verificationStatus = :rejected, rejectionReason = :reason, verifiedBy = :vby, verifiedAt = :vat REMOVE GSI1PK, GSI1SK")
                                .conditionExpression("verificationStatus = :pending")
                                .expressionAttributeValues(Map.of(
                                                ":rejected", AttributeValue.fromS("REJECTED"),
                                                ":reason", AttributeValue.fromS(reason),
                                                ":vby", AttributeValue.fromS(actor.subject()),
                                                ":vat",
                                                AttributeValue.fromS(DynamoDbKeyFactory.formatUtcTimestamp(now)),
                                                ":pending", AttributeValue.fromS("PENDING_VERIFICATION")))
                                .build()).build());
                items.add(putAudit(tenantId, venueId, announcementId, versionNumber, "VERSION_REJECTED",
                                actor.subject(), reason, now));
                items.add(putIdempotency(tenantId, venueId, "REJECT", actor, idempotencyKey, requestHash,
                                announcementId, 200, now));

                executeTransaction(items);
                return new TxResult(announcementId, versionNumber, 0L, false);
        }

        public TxResult publishInitial(
                        String tenantId, String venueId, String announcementId, int versionNumber,
                        long expectedAggregateRevision, long nextPublicationRevision,
                        String domainType, String category, String priority, String title, String message,
                        String location, String scheduledTime, String requiredAction,
                        SubjectReferenceEmbeddable subjectRef, Map<String, String> domainAttributes,
                        String expectedContentFingerprint, Instant expiresAt, boolean requireSubjectLock,
                        ActorContext actor, String idempotencyKey, String requestHash, Instant now) {

                Optional<TxResult> replay = checkIdempotency(tenantId, venueId, "PUBLISH_INITIAL", actor,
                                idempotencyKey, requestHash, now, announcementId, versionNumber,
                                nextPublicationRevision);
                if (replay.isPresent()) {
                        return replay.get();
                }

                DynamoDbKey metaKey = DynamoDbKeyFactory.announcementMetaKey(tenantId, venueId, announcementId);
                DynamoDbKey verKey = DynamoDbKeyFactory.announcementVersionKey(tenantId, venueId, announcementId,
                                versionNumber);
                DynamoDbKey curKey = DynamoDbKeyFactory.currentPublicationKey(tenantId, venueId, announcementId);

                CurrentPublicationItem current = buildCurrentPublication(
                                curKey, tenantId, venueId, announcementId, versionNumber, nextPublicationRevision,
                                category, priority, title, message, location, scheduledTime, requiredAction,
                                subjectRef, domainAttributes, expectedContentFingerprint, now, expiresAt);

                List<TransactWriteItem> items = new ArrayList<>();
                addAuthChecks(items, tenantId, venueId, actor);
                items.add(TransactWriteItem.builder().update(Update.builder()
                                .tableName(tableName)
                                .key(keyMap(verKey))
                                .updateExpression("SET publicationStatus = :pub")
                                .conditionExpression(
                                                "verificationStatus = :ver AND publicationStatus = :notPub AND contentFingerprint = :fp")
                                .expressionAttributeValues(Map.of(
                                                ":pub", AttributeValue.fromS("PUBLISHED"),
                                                ":ver", AttributeValue.fromS("VERIFIED"),
                                                ":notPub", AttributeValue.fromS("NOT_PUBLISHED"),
                                                ":fp", AttributeValue.fromS(expectedContentFingerprint)))
                                .build()).build());
                items.add(TransactWriteItem.builder().update(Update.builder()
                                .tableName(tableName)
                                .key(keyMap(metaKey))
                                .updateExpression(
                                                "SET currentlyPublishedVersion = :verNum, latestVerifiedVersion = :verNum, publicationSequence = :pubSeq, aggregateRevision = aggregateRevision + :one, updatedAt = :now")
                                .conditionExpression(
                                                "aggregateRevision = :expRev AND currentlyPublishedVersion = :zero")
                                .expressionAttributeValues(Map.of(
                                                ":verNum", AttributeValue.fromN(String.valueOf(versionNumber)),
                                                ":pubSeq",
                                                AttributeValue.fromN(String.valueOf(nextPublicationRevision)),
                                                ":one", AttributeValue.fromN("1"),
                                                ":now",
                                                AttributeValue.fromS(DynamoDbKeyFactory.formatUtcTimestamp(now)),
                                                ":expRev",
                                                AttributeValue.fromN(String.valueOf(expectedAggregateRevision)),
                                                ":zero", AttributeValue.fromN("0")))
                                .build()).build());
                items.add(putNew(currentSchema.itemToMap(current, true)));

                if (requireSubjectLock && subjectRef != null
                                && !"GENERAL".equalsIgnoreCase(subjectRef.getSubjectType())) {
                        DynamoDbKey lockKey = DynamoDbKeyFactory.subjectLockKey(
                                        tenantId, venueId, domainType, subjectRef.getSubjectType(),
                                        subjectRef.getSubjectIdentifier(), subjectRef.getOccurrenceKey(), category);
                        SubjectLockItem lock = new SubjectLockItem();
                        lock.setPk(lockKey.pk());
                        lock.setSk(lockKey.sk());
                        lock.setTenantId(tenantId);
                        lock.setVenueId(venueId);
                        lock.setDomainType(domainType);
                        lock.setSubjectType(subjectRef.getSubjectType());
                        lock.setSubjectIdentifier(subjectRef.getSubjectIdentifier());
                        lock.setOccurrenceKey(subjectRef.getOccurrenceKey());
                        lock.setCategory(category);
                        lock.setAnnouncementId(announcementId);
                        lock.setPublicationRevision(nextPublicationRevision);
                        lock.setAcquiredAt(now);
                        items.add(putNew(lockSchema.itemToMap(lock, true)));
                }

                items.add(putAudit(tenantId, venueId, announcementId, versionNumber, "ANNOUNCEMENT_PUBLISHED",
                                actor.subject(), null, now));
                items.add(putIdempotency(tenantId, venueId, "PUBLISH_INITIAL", actor, idempotencyKey, requestHash,
                                announcementId, 200, now));

                executeTransaction(items);
                return new TxResult(announcementId, versionNumber, nextPublicationRevision, false);
        }

        public TxResult supersedePublication(
                        String tenantId, String venueId, String announcementId,
                        int oldVersionNumber, int newVersionNumber,
                        long expectedAggregateRevision, long expectedPublicationRevision, long nextPublicationRevision,
                        String domainType, String category, String priority, String title, String message,
                        String location, String scheduledTime, String requiredAction,
                        SubjectReferenceEmbeddable subjectRef, Map<String, String> domainAttributes,
                        String expectedNewContentFingerprint, Instant expiresAt, boolean requireSubjectLock,
                        String reconciliationId,
                        ActorContext actor, String idempotencyKey, String requestHash, Instant now) {

                Optional<TxResult> replay = checkIdempotency(tenantId, venueId, "SUPERSEDE", actor, idempotencyKey,
                                requestHash, now, announcementId, newVersionNumber, nextPublicationRevision);
                if (replay.isPresent()) {
                        return replay.get();
                }

                DynamoDbKey metaKey = DynamoDbKeyFactory.announcementMetaKey(tenantId, venueId, announcementId);
                DynamoDbKey oldVerKey = DynamoDbKeyFactory.announcementVersionKey(tenantId, venueId, announcementId,
                                oldVersionNumber);
                DynamoDbKey newVerKey = DynamoDbKeyFactory.announcementVersionKey(tenantId, venueId, announcementId,
                                newVersionNumber);
                DynamoDbKey curKey = DynamoDbKeyFactory.currentPublicationKey(tenantId, venueId, announcementId);

                CurrentPublicationItem nextCurrent = buildCurrentPublication(
                                curKey, tenantId, venueId, announcementId, newVersionNumber, nextPublicationRevision,
                                category, priority, title, message, location, scheduledTime, requiredAction,
                                subjectRef, domainAttributes, expectedNewContentFingerprint, now, expiresAt);

                List<TransactWriteItem> items = new ArrayList<>();
                addAuthChecks(items, tenantId, venueId, actor);
                if (reconciliationId != null && !reconciliationId.isBlank()) {
                        DynamoDbKey reconKey = DynamoDbKeyFactory.reconciliationKey(tenantId, venueId,
                                        reconciliationId);
                        items.add(TransactWriteItem.builder().conditionCheck(ConditionCheck.builder()
                                        .tableName(tableName)
                                        .key(keyMap(reconKey))
                                        .conditionExpression(
                                                        "#s = :resolved AND resolutionType = :approveSup AND selectedAnnouncementId = :annId AND selectedVersion = :newVer AND expectedPublicationRevision = :expPubRev")
                                        .expressionAttributeNames(Map.of("#s", "status"))
                                        .expressionAttributeValues(Map.of(
                                                        ":resolved", AttributeValue.fromS("RESOLVED"),
                                                        ":approveSup", AttributeValue.fromS("APPROVE_SUPERSESSION"),
                                                        ":annId", AttributeValue.fromS(announcementId),
                                                        ":newVer", AttributeValue.fromN(String.valueOf(newVersionNumber)),
                                                        ":expPubRev",
                                                        AttributeValue.fromN(
                                                                        String.valueOf(expectedPublicationRevision))))
                                        .build()).build());
                }
                items.add(TransactWriteItem.builder().update(Update.builder()
                                .tableName(tableName)
                                .key(keyMap(oldVerKey))
                                .updateExpression("SET publicationStatus = :sup")
                                .conditionExpression("publicationStatus = :pub")
                                .expressionAttributeValues(Map.of(
                                                ":sup", AttributeValue.fromS("SUPERSEDED"),
                                                ":pub", AttributeValue.fromS("PUBLISHED")))
                                .build()).build());
                items.add(TransactWriteItem.builder().update(Update.builder()
                                .tableName(tableName)
                                .key(keyMap(newVerKey))
                                .updateExpression("SET publicationStatus = :pub")
                                .conditionExpression(
                                                "verificationStatus = :ver AND publicationStatus = :notPub AND contentFingerprint = :fp")
                                .expressionAttributeValues(Map.of(
                                                ":pub", AttributeValue.fromS("PUBLISHED"),
                                                ":ver", AttributeValue.fromS("VERIFIED"),
                                                ":notPub", AttributeValue.fromS("NOT_PUBLISHED"),
                                                ":fp", AttributeValue.fromS(expectedNewContentFingerprint)))
                                .build()).build());
                items.add(TransactWriteItem.builder().update(Update.builder()
                                .tableName(tableName)
                                .key(keyMap(metaKey))
                                .updateExpression(
                                                "SET currentlyPublishedVersion = :newVer, latestVerifiedVersion = :newVer, publicationSequence = :pubSeq, aggregateRevision = aggregateRevision + :one, updatedAt = :now")
                                .conditionExpression(
                                                "aggregateRevision = :expRev AND currentlyPublishedVersion = :oldVer")
                                .expressionAttributeValues(Map.of(
                                                ":newVer", AttributeValue.fromN(String.valueOf(newVersionNumber)),
                                                ":pubSeq",
                                                AttributeValue.fromN(String.valueOf(nextPublicationRevision)),
                                                ":one", AttributeValue.fromN("1"),
                                                ":now",
                                                AttributeValue.fromS(DynamoDbKeyFactory.formatUtcTimestamp(now)),
                                                ":expRev",
                                                AttributeValue.fromN(String.valueOf(expectedAggregateRevision)),
                                                ":oldVer", AttributeValue.fromN(String.valueOf(oldVersionNumber))))
                                .build()).build());
                items.add(TransactWriteItem.builder().put(Put.builder()
                                .tableName(tableName)
                                .item(currentSchema.itemToMap(nextCurrent, true))
                                .conditionExpression("publicationRevision = :expPubRev")
                                .expressionAttributeValues(Map.of(
                                                ":expPubRev",
                                                AttributeValue.fromN(String.valueOf(expectedPublicationRevision))))
                                .build()).build());

                if (requireSubjectLock && subjectRef != null
                                && !"GENERAL".equalsIgnoreCase(subjectRef.getSubjectType())) {
                        DynamoDbKey lockKey = DynamoDbKeyFactory.subjectLockKey(
                                        tenantId, venueId, domainType, subjectRef.getSubjectType(),
                                        subjectRef.getSubjectIdentifier(), subjectRef.getOccurrenceKey(), category);
                        items.add(TransactWriteItem.builder().update(Update.builder()
                                        .tableName(tableName)
                                        .key(keyMap(lockKey))
                                        .updateExpression("SET publicationRevision = :nextPubRev")
                                        .conditionExpression(
                                                        "announcementId = :annId AND publicationRevision = :expPubRev")
                                        .expressionAttributeValues(Map.of(
                                                        ":nextPubRev",
                                                        AttributeValue.fromN(String.valueOf(nextPublicationRevision)),
                                                        ":annId", AttributeValue.fromS(announcementId),
                                                        ":expPubRev",
                                                        AttributeValue.fromN(
                                                                        String.valueOf(expectedPublicationRevision))))
                                        .build()).build());
                }

                items.add(putAudit(tenantId, venueId, announcementId, newVersionNumber, "VERSION_SUPERSEDED",
                                actor.subject(), null, now));
                items.add(putIdempotency(tenantId, venueId, "SUPERSEDE", actor, idempotencyKey, requestHash,
                                announcementId, 200, now));

                executeTransaction(items);
                return new TxResult(announcementId, newVersionNumber, nextPublicationRevision, false);
        }

        public TxResult withdrawPublished(
                        String tenantId, String venueId, String announcementId, int currentVersionNumber,
                        long expectedAggregateRevision, long expectedPublicationRevision, String reason,
                        String domainType, String category, SubjectReferenceEmbeddable subjectRef,
                        boolean hasSubjectLock,
                        ActorContext actor, String idempotencyKey, String requestHash, Instant now) {

                Optional<TxResult> replay = checkIdempotency(tenantId, venueId, "WITHDRAW", actor, idempotencyKey,
                                requestHash, now, announcementId, currentVersionNumber, expectedAggregateRevision + 1);
                if (replay.isPresent()) {
                        return replay.get();
                }

                DynamoDbKey metaKey = DynamoDbKeyFactory.announcementMetaKey(tenantId, venueId, announcementId);
                DynamoDbKey verKey = DynamoDbKeyFactory.announcementVersionKey(tenantId, venueId, announcementId,
                                currentVersionNumber);
                DynamoDbKey curKey = DynamoDbKeyFactory.currentPublicationKey(tenantId, venueId, announcementId);

                List<TransactWriteItem> items = new ArrayList<>();
                addAuthChecks(items, tenantId, venueId, actor);
                items.add(TransactWriteItem.builder().update(Update.builder()
                                .tableName(tableName)
                                .key(keyMap(verKey))
                                .updateExpression("SET publicationStatus = :wdr")
                                .conditionExpression("publicationStatus = :pub")
                                .expressionAttributeValues(Map.of(
                                                ":wdr", AttributeValue.fromS("WITHDRAWN"),
                                                ":pub", AttributeValue.fromS("PUBLISHED")))
                                .build()).build());
                items.add(TransactWriteItem.builder().update(Update.builder()
                                .tableName(tableName)
                                .key(keyMap(metaKey))
                                .updateExpression(
                                                "SET currentlyPublishedVersion = :zero, aggregateRevision = aggregateRevision + :one, updatedAt = :now")
                                .conditionExpression(
                                                "aggregateRevision = :expRev AND currentlyPublishedVersion = :curVer")
                                .expressionAttributeValues(Map.of(
                                                ":zero", AttributeValue.fromN("0"),
                                                ":one", AttributeValue.fromN("1"),
                                                ":now",
                                                AttributeValue.fromS(DynamoDbKeyFactory.formatUtcTimestamp(now)),
                                                ":expRev",
                                                AttributeValue.fromN(String.valueOf(expectedAggregateRevision)),
                                                ":curVer", AttributeValue.fromN(String.valueOf(currentVersionNumber))))
                                .build()).build());
                items.add(TransactWriteItem.builder().delete(Delete.builder()
                                .tableName(tableName)
                                .key(keyMap(curKey))
                                .conditionExpression("publicationRevision = :expPubRev")
                                .expressionAttributeValues(Map.of(":expPubRev",
                                                AttributeValue.fromN(String.valueOf(expectedPublicationRevision))))
                                .build()).build());

                if (hasSubjectLock && subjectRef != null && !"GENERAL".equalsIgnoreCase(subjectRef.getSubjectType())) {
                        DynamoDbKey lockKey = DynamoDbKeyFactory.subjectLockKey(
                                        tenantId, venueId, domainType, subjectRef.getSubjectType(),
                                        subjectRef.getSubjectIdentifier(), subjectRef.getOccurrenceKey(), category);
                        items.add(TransactWriteItem.builder().delete(Delete.builder()
                                        .tableName(tableName)
                                        .key(keyMap(lockKey))
                                        .conditionExpression(
                                                        "announcementId = :annId AND publicationRevision = :expPubRev")
                                        .expressionAttributeValues(Map.of(
                                                        ":annId", AttributeValue.fromS(announcementId),
                                                        ":expPubRev",
                                                        AttributeValue.fromN(
                                                                        String.valueOf(expectedPublicationRevision))))
                                        .build()).build());
                }

                items.add(putAudit(tenantId, venueId, announcementId, currentVersionNumber, "ANNOUNCEMENT_WITHDRAWN",
                                actor.subject(), reason, now));
                items.add(putIdempotency(tenantId, venueId, "WITHDRAW", actor, idempotencyKey, requestHash,
                                announcementId, 200, now));

                executeTransaction(items);
                return new TxResult(announcementId, currentVersionNumber, expectedAggregateRevision + 1, false);
        }

        public void expirePublished(
                        String tenantId, String venueId, String announcementId, int currentVersionNumber,
                        long expectedAggregateRevision, long expectedPublicationRevision,
                        String domainType, String category, SubjectReferenceEmbeddable subjectRef,
                        boolean hasSubjectLock,
                        Instant now) {

                DynamoDbKey metaKey = DynamoDbKeyFactory.announcementMetaKey(tenantId, venueId, announcementId);
                DynamoDbKey verKey = DynamoDbKeyFactory.announcementVersionKey(tenantId, venueId, announcementId,
                                currentVersionNumber);
                DynamoDbKey curKey = DynamoDbKeyFactory.currentPublicationKey(tenantId, venueId, announcementId);

                List<TransactWriteItem> items = new ArrayList<>();
                items.add(TransactWriteItem.builder().update(Update.builder()
                                .tableName(tableName)
                                .key(keyMap(verKey))
                                .updateExpression("SET publicationStatus = :exp")
                                .conditionExpression("publicationStatus = :pub")
                                .expressionAttributeValues(Map.of(
                                                ":exp", AttributeValue.fromS("EXPIRED"),
                                                ":pub", AttributeValue.fromS("PUBLISHED")))
                                .build()).build());
                items.add(TransactWriteItem.builder().update(Update.builder()
                                .tableName(tableName)
                                .key(keyMap(metaKey))
                                .updateExpression(
                                                "SET currentlyPublishedVersion = :zero, aggregateRevision = aggregateRevision + :one, updatedAt = :now")
                                .conditionExpression(
                                                "aggregateRevision = :expRev AND currentlyPublishedVersion = :curVer")
                                .expressionAttributeValues(Map.of(
                                                ":zero", AttributeValue.fromN("0"),
                                                ":one", AttributeValue.fromN("1"),
                                                ":now",
                                                AttributeValue.fromS(DynamoDbKeyFactory.formatUtcTimestamp(now)),
                                                ":expRev",
                                                AttributeValue.fromN(String.valueOf(expectedAggregateRevision)),
                                                ":curVer", AttributeValue.fromN(String.valueOf(currentVersionNumber))))
                                .build()).build());
                items.add(TransactWriteItem.builder().delete(Delete.builder()
                                .tableName(tableName)
                                .key(keyMap(curKey))
                                .conditionExpression("publicationRevision = :expPubRev AND expiresAt <= :now")
                                .expressionAttributeValues(Map.of(
                                                ":expPubRev",
                                                AttributeValue.fromN(String.valueOf(expectedPublicationRevision)),
                                                ":now",
                                                AttributeValue.fromS(DynamoDbKeyFactory.formatUtcTimestamp(now))))
                                .build()).build());

                if (hasSubjectLock && subjectRef != null && !"GENERAL".equalsIgnoreCase(subjectRef.getSubjectType())) {
                        DynamoDbKey lockKey = DynamoDbKeyFactory.subjectLockKey(
                                        tenantId, venueId, domainType, subjectRef.getSubjectType(),
                                        subjectRef.getSubjectIdentifier(), subjectRef.getOccurrenceKey(), category);
                        items.add(TransactWriteItem.builder().delete(Delete.builder()
                                        .tableName(tableName)
                                        .key(keyMap(lockKey))
                                        .conditionExpression(
                                                        "announcementId = :annId AND publicationRevision = :expPubRev")
                                        .expressionAttributeValues(Map.of(
                                                        ":annId", AttributeValue.fromS(announcementId),
                                                        ":expPubRev",
                                                        AttributeValue.fromN(
                                                                        String.valueOf(expectedPublicationRevision))))
                                        .build()).build());
                }

                items.add(putAudit(tenantId, venueId, announcementId, currentVersionNumber, "ANNOUNCEMENT_EXPIRED",
                                "SYSTEM", null, now));
                executeTransaction(items);
        }

        public TxResult withdrawDraft(
                        String tenantId, String venueId, String announcementId, int versionNumber,
                        long expectedDraftRevision, String reason,
                        ActorContext actor, String idempotencyKey, String requestHash, Instant now) {

                Optional<TxResult> replay = checkIdempotency(tenantId, venueId, "WITHDRAW_DRAFT", actor, idempotencyKey,
                                requestHash, now, announcementId, versionNumber, expectedDraftRevision);
                if (replay.isPresent()) {
                        return replay.get();
                }

                DynamoDbKey verKey = DynamoDbKeyFactory.announcementVersionKey(tenantId, venueId, announcementId,
                                versionNumber);
                List<TransactWriteItem> items = new ArrayList<>();
                addAuthChecks(items, tenantId, venueId, actor);
                items.add(TransactWriteItem.builder().update(Update.builder()
                                .tableName(tableName)
                                .key(keyMap(verKey))
                                .updateExpression("SET verificationStatus = :wdr, rejectionReason = :reason")
                                .conditionExpression("verificationStatus = :draft AND draftRevision = :expRev")
                                .expressionAttributeValues(Map.of(
                                                ":wdr", AttributeValue.fromS("WITHDRAWN"),
                                                ":reason", AttributeValue.fromS(reason),
                                                ":draft", AttributeValue.fromS("DRAFT"),
                                                ":expRev", AttributeValue.fromN(String.valueOf(expectedDraftRevision))))
                                .build()).build());
                items.add(putAudit(tenantId, venueId, announcementId, versionNumber, "ANNOUNCEMENT_WITHDRAWN",
                                actor.subject(), reason, now));
                items.add(putIdempotency(tenantId, venueId, "WITHDRAW_DRAFT", actor, idempotencyKey, requestHash,
                                announcementId, 200, now));

                executeTransaction(items);
                return new TxResult(announcementId, versionNumber, expectedDraftRevision, false);
        }

        public void resolveConflict(
                        String tenantId, String venueId, String reconId, String resolutionType,
                        String selectedAnnouncementId, int selectedVersion,
                        long expectedPublicationRevision, ActorContext actor, String idempotencyKey, String requestHash,
                        Instant now) {

                DynamoDbKey reconKey = DynamoDbKeyFactory.reconciliationKey(tenantId, venueId, reconId);
                List<TransactWriteItem> items = new ArrayList<>();
                addAuthChecks(items, tenantId, venueId, actor);
                items.add(TransactWriteItem.builder().update(Update.builder()
                                .tableName(tableName)
                                .key(keyMap(reconKey))
                                .updateExpression(
                                                "SET #s = :resolved, resolutionType = :resType, selectedAnnouncementId = :selAnn, selectedVersion = :selVer, expectedPublicationRevision = :expPubRev, resolvedBy = :rby, resolvedAt = :rat REMOVE GSI1PK, GSI1SK")
                                .conditionExpression("#s = :pending")
                                .expressionAttributeNames(Map.of("#s", "status"))
                                .expressionAttributeValues(Map.of(
                                                ":resolved", AttributeValue.fromS("RESOLVED"),
                                                ":resType", AttributeValue.fromS(resolutionType),
                                                ":selAnn", AttributeValue.fromS(selectedAnnouncementId),
                                                ":selVer", AttributeValue.fromN(String.valueOf(selectedVersion)),
                                                ":expPubRev",
                                                AttributeValue.fromN(String.valueOf(expectedPublicationRevision)),
                                                ":rby", AttributeValue.fromS(actor.subject()),
                                                ":rat",
                                                AttributeValue.fromS(DynamoDbKeyFactory.formatUtcTimestamp(now)),
                                                ":pending", AttributeValue.fromS("PENDING")))
                                .build()).build());
                items.add(putAudit(tenantId, venueId, selectedAnnouncementId, 0, "CONFLICT_RESOLVED", actor.subject(),
                                reconId, now));
                items.add(putIdempotency(tenantId, venueId, "RESOLVE_CONFLICT", actor, idempotencyKey, requestHash,
                                reconId, 200, now));

                executeTransaction(items);
        }

        private Optional<TxResult> checkIdempotency(
                        String tenantId, String venueId, String op, ActorContext actor,
                        String idempotencyKey, String requestHash, Instant now,
                        String announcementId, int versionNumber, long revision) {
                Optional<IdempotencyItem> existing = idempotencyRepository.findRecord(
                                tenantId, venueId, op, actor.issuer(), actor.subject(), idempotencyKey);
                if (existing.isPresent()) {
                        IdempotencyItem item = existing.get();
                        if (item.getExpiresAt() != null && item.getExpiresAt().isAfter(now)) {
                                if (!requestHash.equals(item.getRequestHash())) {
                                        throw new BusinessConflictException(
                                                        "Idempotency key reused with different request payload");
                                }
                                return Optional.of(new TxResult(item.getResourceId(), versionNumber, revision, true));
                        }
                }
                return Optional.empty();
        }

        private void addAuthChecks(List<TransactWriteItem> items, String tenantId, String venueId, ActorContext actor) {
                DynamoDbKey tenantKey = DynamoDbKeyFactory.tenantKey(tenantId);
                DynamoDbKey venueKey = DynamoDbKeyFactory.venueKey(tenantId, venueId);
                DynamoDbKey memKey = DynamoDbKeyFactory.operatorMembershipKey(tenantId, actor.issuer(),
                                actor.subject());

                items.add(TransactWriteItem.builder().conditionCheck(ConditionCheck.builder()
                                .tableName(tableName)
                                .key(keyMap(tenantKey))
                                .conditionExpression("#s = :active")
                                .expressionAttributeNames(Map.of("#s", "status"))
                                .expressionAttributeValues(Map.of(":active", AttributeValue.fromS("ACTIVE")))
                                .build()).build());

                items.add(TransactWriteItem.builder().conditionCheck(ConditionCheck.builder()
                                .tableName(tableName)
                                .key(keyMap(venueKey))
                                .conditionExpression("#s = :active")
                                .expressionAttributeNames(Map.of("#s", "status"))
                                .expressionAttributeValues(Map.of(":active", AttributeValue.fromS("ACTIVE")))
                                .build()).build());

                items.add(TransactWriteItem.builder().conditionCheck(ConditionCheck.builder()
                                .tableName(tableName)
                                .key(keyMap(memKey))
                                .conditionExpression(
                                                "#s = :active AND membershipRevision = :expMemRev AND contains(#roles, :reqRole) AND attribute_exists(venueIds) AND contains(venueIds, :venueId)")
                                .expressionAttributeNames(Map.of("#s", "status", "#roles", "roles"))
                                .expressionAttributeValues(Map.of(
                                                ":active", AttributeValue.fromS("ACTIVE"),
                                                ":expMemRev",
                                                AttributeValue.fromN(String.valueOf(actor.membershipRevision())),
                                                ":reqRole", AttributeValue.fromS(actor.requiredRole()),
                                                ":venueId", AttributeValue.fromS(venueId)))
                                .build()).build());
        }

        private CurrentPublicationItem buildCurrentPublication(
                        DynamoDbKey curKey, String tenantId, String venueId, String announcementId,
                        int versionNumber, long pubRevision, String category, String priority,
                        String title, String message, String location, String scheduledTime, String requiredAction,
                        SubjectReferenceEmbeddable subjectRef, Map<String, String> domainAttributes,
                        String fingerprint, Instant now, Instant expiresAt) {
                CurrentPublicationItem cur = new CurrentPublicationItem();
                cur.setPk(curKey.pk());
                cur.setSk(curKey.sk());
                cur.setGsi1Pk("PUBFEED#" + DynamoDbKeyFactory.normalizeLowerId(tenantId, "tenantId", 36) + "#"
                                + DynamoDbKeyFactory.normalizeLowerId(venueId, "venueId", 36));
                cur.setGsi1Sk(priorityRank(priority) + "#" + DynamoDbKeyFactory.formatUtcTimestamp(now) + "#"
                                + announcementId);
                if (subjectRef != null) {
                        String si = (subjectRef.getSubjectIdentifier() == null
                                        || subjectRef.getSubjectIdentifier().isBlank())
                                                        ? "NONE"
                                                        : subjectRef.getSubjectIdentifier();
                        cur.setGsi2Pk("SUBJ#" + DynamoDbKeyFactory.normalizeLowerId(tenantId, "tenantId", 36) + "#"
                                        + DynamoDbKeyFactory.normalizeLowerId(venueId, "venueId", 36) + "#"
                                        + subjectRef.getSubjectType() + "#" + si + "#" + subjectRef.getOccurrenceKey());
                        cur.setGsi2Sk(category + "#" + announcementId);
                }
                cur.setAnnouncementId(announcementId);
                cur.setTenantId(tenantId);
                cur.setVenueId(venueId);
                cur.setPublishedVersionNumber(versionNumber);
                cur.setPublicationRevision(pubRevision);
                cur.setCategory(category);
                cur.setPriority(priority);
                cur.setTitle(title);
                cur.setMessage(message);
                cur.setLocation(location);
                cur.setScheduledTime(scheduledTime);
                cur.setRequiredAction(requiredAction);
                cur.setSubjectReference(subjectRef);
                cur.setDomainAttributes(domainAttributes);
                cur.setSourceContentFingerprint(fingerprint);
                cur.setPublishedAt(now);
                cur.setExpiresAt(expiresAt);
                return cur;
        }

        private String priorityRank(String priority) {
                return switch (priority == null ? "NORMAL" : priority.toUpperCase()) {
                        case "CRITICAL" -> "1";
                        case "HIGH" -> "2";
                        case "NORMAL" -> "3";
                        default -> "4";
                };
        }

        private TransactWriteItem putNew(Map<String, AttributeValue> item) {
                return TransactWriteItem.builder().put(Put.builder()
                                .tableName(tableName)
                                .item(item)
                                .conditionExpression("attribute_not_exists(PK)")
                                .build()).build();
        }

        private TransactWriteItem putAudit(String tenantId, String venueId, String announcementId, int versionNumber,
                        String action, String actorId, String reason, Instant now) {
                String eventId = UUID.randomUUID().toString();
                DynamoDbKey key = DynamoDbKeyFactory.auditEventKey(tenantId, venueId, announcementId, now, eventId);
                AuditEventItem audit = new AuditEventItem();
                audit.setPk(key.pk());
                audit.setSk(key.sk());
                audit.setGsi1Pk("AUDIT#" + DynamoDbKeyFactory.normalizeLowerId(tenantId, "tenantId", 36) + "#"
                                + DynamoDbKeyFactory.normalizeLowerId(venueId, "venueId", 36));
                audit.setGsi1Sk(DynamoDbKeyFactory.formatUtcTimestamp(now) + "#" + eventId);
                audit.setEventId(eventId);
                audit.setTenantId(tenantId);
                audit.setVenueId(venueId);
                audit.setAnnouncementId(announcementId);
                audit.setVersionNumber(versionNumber);
                audit.setAction(action);
                audit.setActorId(actorId);
                audit.setReason(reason);
                audit.setTimestamp(now);
                return putNew(auditSchema.itemToMap(audit, true));
        }

        private TransactWriteItem putIdempotency(String tenantId, String venueId, String op, ActorContext actor,
                        String idempotencyKey, String requestHash, String resourceId,
                        int responseStatus, Instant now) {
                DynamoDbKey key = DynamoDbKeyFactory.idempotencyKey(tenantId, venueId, op, actor.issuer(),
                                actor.subject(), idempotencyKey);
                Instant exp = now.plus(IDEMPOTENCY_TTL);
                IdempotencyItem idem = new IdempotencyItem();
                idem.setPk(key.pk());
                idem.setSk(key.sk());
                idem.setIdempotencyKey(idempotencyKey);
                idem.setTenantId(tenantId);
                idem.setVenueId(venueId);
                idem.setOperationType(op);
                idem.setCallerHash(DynamoDbKeyFactory.sha256Hex(actor.issuer() + "|" + actor.subject()));
                idem.setRequestHash(requestHash);
                idem.setStatus("COMPLETED");
                idem.setResponseStatus(responseStatus);
                idem.setResourceId(resourceId);
                idem.setCreatedAt(now);
                idem.setExpiresAt(exp);
                idem.setTtlEpochSeconds(exp.getEpochSecond());
                return TransactWriteItem.builder().put(Put.builder()
                                .tableName(tableName)
                                .item(idemSchema.itemToMap(idem, true))
                                .conditionExpression("attribute_not_exists(PK) OR expiresAt <= :now")
                                .expressionAttributeValues(Map.of(":now",
                                                AttributeValue.fromS(DynamoDbKeyFactory.formatUtcTimestamp(now))))
                                .build()).build();
        }

        private Map<String, AttributeValue> keyMap(DynamoDbKey key) {
                return Map.of("PK", AttributeValue.fromS(key.pk()), "SK", AttributeValue.fromS(key.sk()));
        }

        private void executeTransaction(List<TransactWriteItem> items) {
                try {
                        dynamoDbClient.transactWriteItems(TransactWriteItemsRequest.builder()
                                        .transactItems(items)
                                        .build());
                } catch (TransactionCanceledException e) {
                        throw new BusinessConflictException(
                                        "Transaction rejected due to state, revision, lock, or authorization condition");
                }
        }
}
