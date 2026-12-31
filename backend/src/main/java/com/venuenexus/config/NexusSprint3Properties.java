package com.venuenexus.config;

import jakarta.validation.Valid;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.validation.annotation.Validated;

/**
 * Validated Sprint 3 configuration properties covering payment, session handoff/order-view,
 * refund, ticket, webhook, workflow, AI gateway, notifications, and stock settings (TRD §6).
 */
@Validated
@ConfigurationProperties(prefix = "nexus")
public class NexusSprint3Properties {

    @Valid
    @NotNull
    private Payment payment = new Payment();

    @Valid
    @NotNull
    private Refund refund = new Refund();

    @Valid
    @NotNull
    private Ticket ticket = new Ticket();

    @Valid
    @NotNull
    private Webhook webhook = new Webhook();

    @Valid
    @NotNull
    private Workflow workflow = new Workflow();

    @Valid
    @NotNull
    private Ai ai = new Ai();

    @Valid
    @NotNull
    private Notifications notifications = new Notifications();

    @Valid
    @NotNull
    private Stock stock = new Stock();

    @Valid
    @NotNull
    private Reconcile reconcile = new Reconcile();

    @Valid
    @NotNull
    private Storage storage = new Storage();

    @Valid
    @NotNull
    private Events events = new Events();

    public Payment getPayment() {
        return payment;
    }

    public void setPayment(Payment payment) {
        this.payment = payment;
    }

    public Refund getRefund() {
        return refund;
    }

    public void setRefund(Refund refund) {
        this.refund = refund;
    }

    public Ticket getTicket() {
        return ticket;
    }

    public void setTicket(Ticket ticket) {
        this.ticket = ticket;
    }

    public Webhook getWebhook() {
        return webhook;
    }

    public void setWebhook(Webhook webhook) {
        this.webhook = webhook;
    }

    public Workflow getWorkflow() {
        return workflow;
    }

    public void setWorkflow(Workflow workflow) {
        this.workflow = workflow;
    }

    public Ai getAi() {
        return ai;
    }

    public void setAi(Ai ai) {
        this.ai = ai;
    }

    public Notifications getNotifications() {
        return notifications;
    }

    public void setNotifications(Notifications notifications) {
        this.notifications = notifications;
    }

    public Stock getStock() {
        return stock;
    }

    public void setStock(Stock stock) {
        this.stock = stock;
    }

    public Reconcile getReconcile() {
        return reconcile;
    }

    public void setReconcile(Reconcile reconcile) {
        this.reconcile = reconcile;
    }

    public Storage getStorage() {
        return storage;
    }

    public void setStorage(Storage storage) {
        this.storage = storage;
    }

    public Events getEvents() {
        return events;
    }

    public void setEvents(Events events) {
        this.events = events;
    }

    public static class Payment {
        @NotBlank
        private String provider = "fake";
        @NotBlank
        private String currency = "INR";
        private boolean offlineSettlementDefault = false;
        @Min(1)
        private int createdTtlMinutes = 30;
        @Min(1)
        private int checkoutTimeoutMinutes = 15;
        @Min(1)
        private int confirmPollSeconds = 5;
        private String razorpayKeyId = "";
        private String razorpayKeySecret = "";
        private String razorpayWebhookSecret = "";

        public String getProvider() {
            return provider;
        }

        public void setProvider(String provider) {
            this.provider = provider;
        }

        public String getCurrency() {
            return currency;
        }

        public void setCurrency(String currency) {
            this.currency = currency;
        }

        public boolean isOfflineSettlementDefault() {
            return offlineSettlementDefault;
        }

        public void setOfflineSettlementDefault(boolean offlineSettlementDefault) {
            this.offlineSettlementDefault = offlineSettlementDefault;
        }

        public int getCreatedTtlMinutes() {
            return createdTtlMinutes;
        }

        public void setCreatedTtlMinutes(int createdTtlMinutes) {
            this.createdTtlMinutes = createdTtlMinutes;
        }

        public int getCheckoutTimeoutMinutes() {
            return checkoutTimeoutMinutes;
        }

        public void setCheckoutTimeoutMinutes(int checkoutTimeoutMinutes) {
            this.checkoutTimeoutMinutes = checkoutTimeoutMinutes;
        }

        public int getConfirmPollSeconds() {
            return confirmPollSeconds;
        }

        public void setConfirmPollSeconds(int confirmPollSeconds) {
            this.confirmPollSeconds = confirmPollSeconds;
        }

        public String getRazorpayKeyId() {
            return razorpayKeyId;
        }

        public void setRazorpayKeyId(String razorpayKeyId) {
            this.razorpayKeyId = razorpayKeyId;
        }

        public String getRazorpayKeySecret() {
            return razorpayKeySecret;
        }

        public void setRazorpayKeySecret(String razorpayKeySecret) {
            this.razorpayKeySecret = razorpayKeySecret;
        }

        public String getRazorpayWebhookSecret() {
            return razorpayWebhookSecret;
        }

        public void setRazorpayWebhookSecret(String razorpayWebhookSecret) {
            this.razorpayWebhookSecret = razorpayWebhookSecret;
        }
    }

    public static class Refund {
        @Min(0)
        private int defaultWindowDays = 7;
        @Min(1)
        private int approvalTimeoutHours = 72;

        public int getDefaultWindowDays() {
            return defaultWindowDays;
        }

        public void setDefaultWindowDays(int defaultWindowDays) {
            this.defaultWindowDays = defaultWindowDays;
        }

        public int getApprovalTimeoutHours() {
            return approvalTimeoutHours;
        }

        public void setApprovalTimeoutHours(int approvalTimeoutHours) {
            this.approvalTimeoutHours = approvalTimeoutHours;
        }
    }

    public static class Ticket {
        @Min(1)
        private int lateAfterMinutes = 15;

        public int getLateAfterMinutes() {
            return lateAfterMinutes;
        }

        public void setLateAfterMinutes(int lateAfterMinutes) {
            this.lateAfterMinutes = lateAfterMinutes;
        }
    }

    public static class Webhook {
        @Min(1)
        private int dedupeTtlHours = 24;
        @Min(1)
        private int topicRetentionHours = 24;

        public int getDedupeTtlHours() {
            return dedupeTtlHours;
        }

        public void setDedupeTtlHours(int dedupeTtlHours) {
            this.dedupeTtlHours = dedupeTtlHours;
        }

        public int getTopicRetentionHours() {
            return topicRetentionHours;
        }

        public void setTopicRetentionHours(int topicRetentionHours) {
            this.topicRetentionHours = topicRetentionHours;
        }
    }

    public static class Workflow {
        private String provider = "jobs";

        public String getProvider() {
            return provider;
        }

        public void setProvider(String provider) {
            this.provider = provider;
        }
    }

    public static class Ai {
        private String provider = "none";
        @Min(100)
        private int timeoutMs = 800;
        private String baseUrl = "http://ai-service:8000";
        private String serviceToken = "";

        public String getProvider() {
            return provider;
        }

        public void setProvider(String provider) {
            this.provider = provider;
        }

        public int getTimeoutMs() {
            return timeoutMs;
        }

        public void setTimeoutMs(int timeoutMs) {
            this.timeoutMs = timeoutMs;
        }

        public String getBaseUrl() {
            return baseUrl;
        }

        public void setBaseUrl(String baseUrl) {
            this.baseUrl = baseUrl;
        }

        public String getServiceToken() {
            return serviceToken;
        }

        public void setServiceToken(String serviceToken) {
            this.serviceToken = serviceToken;
        }
    }

    public static class Notifications {
        @Min(1)
        private int pollSeconds = 10;

        public int getPollSeconds() {
            return pollSeconds;
        }

        public void setPollSeconds(int pollSeconds) {
            this.pollSeconds = pollSeconds;
        }
    }

    public static class Stock {
        private boolean enabled = false;

        public boolean isEnabled() {
            return enabled;
        }

        public void setEnabled(boolean enabled) {
            this.enabled = enabled;
        }
    }

    public static class Reconcile {
        private String cron = "0 0 2 * * *";

        public String getCron() {
            return cron;
        }

        public void setCron(String cron) {
            this.cron = cron;
        }
    }

    public static class Storage {
        @NotBlank
        private String provider = "local";
        @NotBlank
        private String localBasePath = "./build/objectstore";
        private String minioEndpoint = "http://127.0.0.1:9000";
        private String minioPublicEndpoint = "";
        private String minioAccessKey = "";
        private String minioSecretKey = "";
        @NotBlank
        private String receiptsBucket = "receipts";
        @Min(1)
        private int presignExpiryMinutes = 15;

        public String getProvider() {
            return provider;
        }

        public void setProvider(String provider) {
            this.provider = provider;
        }

        public String getLocalBasePath() {
            return localBasePath;
        }

        public void setLocalBasePath(String localBasePath) {
            this.localBasePath = localBasePath;
        }

        public String getMinioEndpoint() {
            return minioEndpoint;
        }

        public void setMinioEndpoint(String minioEndpoint) {
            this.minioEndpoint = minioEndpoint;
        }

        public String getMinioPublicEndpoint() {
            return minioPublicEndpoint;
        }

        public void setMinioPublicEndpoint(String minioPublicEndpoint) {
            this.minioPublicEndpoint = minioPublicEndpoint;
        }

        public String getMinioAccessKey() {
            return minioAccessKey;
        }

        public void setMinioAccessKey(String minioAccessKey) {
            this.minioAccessKey = minioAccessKey;
        }

        public String getMinioSecretKey() {
            return minioSecretKey;
        }

        public void setMinioSecretKey(String minioSecretKey) {
            this.minioSecretKey = minioSecretKey;
        }

        public String getReceiptsBucket() {
            return receiptsBucket;
        }

        public void setReceiptsBucket(String receiptsBucket) {
            this.receiptsBucket = receiptsBucket;
        }

        public int getPresignExpiryMinutes() {
            return presignExpiryMinutes;
        }

        public void setPresignExpiryMinutes(int presignExpiryMinutes) {
            this.presignExpiryMinutes = presignExpiryMinutes;
        }
    }

    public static class Events {
        private boolean relayEnabled = true;
        private boolean kafkaEnabled = false;
        @Min(100)
        private long relayIntervalMs = 1000L;
        @Min(1)
        private int relayBatchSize = 50;
        @Min(1)
        private int initialBackoffSeconds = 1;
        @Min(1)
        private int maxBackoffSeconds = 60;
        @Min(1)
        private int maxAttempts = 5;
        @NotBlank
        private String ordersTopic = "orders";
        @NotBlank
        private String ticketsTopic = "tickets";
        @NotBlank
        private String paymentsTopic = "payments";
        @NotBlank
        private String refundsTopic = "refunds";
        @NotBlank
        private String receiptsTopic = "receipts";
        @NotBlank
        private String sessionsTopic = "sessions";
        @NotBlank
        private String webhookRawTopic = "payments.webhook.raw";

        public boolean isRelayEnabled() {
            return relayEnabled;
        }

        public void setRelayEnabled(boolean relayEnabled) {
            this.relayEnabled = relayEnabled;
        }

        public boolean isKafkaEnabled() {
            return kafkaEnabled;
        }

        public void setKafkaEnabled(boolean kafkaEnabled) {
            this.kafkaEnabled = kafkaEnabled;
        }

        public long getRelayIntervalMs() {
            return relayIntervalMs;
        }

        public void setRelayIntervalMs(long relayIntervalMs) {
            this.relayIntervalMs = relayIntervalMs;
        }

        public int getRelayBatchSize() {
            return relayBatchSize;
        }

        public void setRelayBatchSize(int relayBatchSize) {
            this.relayBatchSize = relayBatchSize;
        }

        public int getInitialBackoffSeconds() {
            return initialBackoffSeconds;
        }

        public void setInitialBackoffSeconds(int initialBackoffSeconds) {
            this.initialBackoffSeconds = initialBackoffSeconds;
        }

        public int getMaxBackoffSeconds() {
            return maxBackoffSeconds;
        }

        public void setMaxBackoffSeconds(int maxBackoffSeconds) {
            this.maxBackoffSeconds = maxBackoffSeconds;
        }

        public int getMaxAttempts() {
            return maxAttempts;
        }

        public void setMaxAttempts(int maxAttempts) {
            this.maxAttempts = maxAttempts;
        }

        public String getOrdersTopic() {
            return ordersTopic;
        }

        public void setOrdersTopic(String ordersTopic) {
            this.ordersTopic = ordersTopic;
        }

        public String getTicketsTopic() {
            return ticketsTopic;
        }

        public void setTicketsTopic(String ticketsTopic) {
            this.ticketsTopic = ticketsTopic;
        }

        public String getPaymentsTopic() {
            return paymentsTopic;
        }

        public void setPaymentsTopic(String paymentsTopic) {
            this.paymentsTopic = paymentsTopic;
        }

        public String getRefundsTopic() {
            return refundsTopic;
        }

        public void setRefundsTopic(String refundsTopic) {
            this.refundsTopic = refundsTopic;
        }

        public String getReceiptsTopic() {
            return receiptsTopic;
        }

        public void setReceiptsTopic(String receiptsTopic) {
            this.receiptsTopic = receiptsTopic;
        }

        public String getSessionsTopic() {
            return sessionsTopic;
        }

        public void setSessionsTopic(String sessionsTopic) {
            this.sessionsTopic = sessionsTopic;
        }

        public String getWebhookRawTopic() {
            return webhookRawTopic;
        }

        public void setWebhookRawTopic(String webhookRawTopic) {
            this.webhookRawTopic = webhookRawTopic;
        }
    }
}
