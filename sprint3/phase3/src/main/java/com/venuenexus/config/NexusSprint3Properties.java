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
}
