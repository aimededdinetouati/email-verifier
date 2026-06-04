package com.example.emailverifier.model;

public class VerifierConfig {
    private int port = 25;
    private int connectTimeoutMs = 5000;
    private int readTimeoutMs = 5000;
    private String heloHost;
    private String mailFrom;
    private boolean useStartTls = true;
    private int perDomainDelayMs = 0;

    public static Builder builder() {
        return new Builder();
    }

    public static class Builder {
        private int port = 25;
        private int connectTimeoutMs = 5000;
        private int readTimeoutMs = 5000;
        private String heloHost;
        private String mailFrom;
        private boolean useStartTls = true;
        private int perDomainDelayMs = 0;

        public Builder port(int port) {
            this.port = port;
            return this;
        }

        public Builder connectTimeoutMs(int connectTimeoutMs) {
            this.connectTimeoutMs = connectTimeoutMs;
            return this;
        }

        public Builder readTimeoutMs(int readTimeoutMs) {
            this.readTimeoutMs = readTimeoutMs;
            return this;
        }

        public Builder heloHost(String heloHost) {
            this.heloHost = heloHost;
            return this;
        }

        public Builder mailFrom(String mailFrom) {
            this.mailFrom = mailFrom;
            return this;
        }

        public Builder useStartTls(boolean useStartTls) {
            this.useStartTls = useStartTls;
            return this;
        }

        public Builder perDomainDelayMs(int perDomainDelayMs) {
            this.perDomainDelayMs = perDomainDelayMs;
            return this;
        }

        public VerifierConfig build() {
            VerifierConfig config = new VerifierConfig();
            config.port = this.port;
            config.connectTimeoutMs = this.connectTimeoutMs;
            config.readTimeoutMs = this.readTimeoutMs;
            config.heloHost = this.heloHost;
            config.mailFrom = this.mailFrom;
            config.useStartTls = this.useStartTls;
            config.perDomainDelayMs = this.perDomainDelayMs;
            return config;
        }
    }

    public int getPort() {
        return port;
    }

    public int getConnectTimeoutMs() {
        return connectTimeoutMs;
    }

    public int getReadTimeoutMs() {
        return readTimeoutMs;
    }

    public String getHeloHost() {
        return heloHost;
    }

    public String getMailFrom() {
        return mailFrom;
    }

    public boolean isUseStartTls() {
        return useStartTls;
    }

    public int getPerDomainDelayMs() {
        return perDomainDelayMs;
    }
}
