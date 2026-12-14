package com.cituccs.studyflow.DTO;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;

@JsonIgnoreProperties(ignoreUnknown = true)
public class PushSubscriptionRequest {

    private String endpoint;
    private String p256dh;
    private String auth;
    private Keys keys;
    private String timezone;
    private String userAgent;

    public PushSubscriptionRequest() {}

    public String getEndpoint() {
        return endpoint;
    }

    public void setEndpoint(String endpoint) {
        this.endpoint = endpoint;
    }

    public String getP256dh() {
        return p256dh;
    }

    public void setP256dh(String p256dh) {
        this.p256dh = p256dh;
    }

    public String getAuth() {
        return auth;
    }

    public void setAuth(String auth) {
        this.auth = auth;
    }

    public Keys getKeys() {
        return keys;
    }

    public void setKeys(Keys keys) {
        this.keys = keys;
    }

    public String getTimezone() {
        return timezone;
    }

    public void setTimezone(String timezone) {
        this.timezone = timezone;
    }

    public String getUserAgent() {
        return userAgent;
    }

    public void setUserAgent(String userAgent) {
        this.userAgent = userAgent;
    }

    public String resolveP256dh() {
        if (p256dh != null && !p256dh.isBlank()) {
            return p256dh;
        }
        return keys != null ? keys.getP256dh() : null;
    }

    public String resolveAuth() {
        if (auth != null && !auth.isBlank()) {
            return auth;
        }
        return keys != null ? keys.getAuth() : null;
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    public static class Keys {
        private String p256dh;
        private String auth;

        public Keys() {}

        public String getP256dh() {
            return p256dh;
        }

        public void setP256dh(String p256dh) {
            this.p256dh = p256dh;
        }

        public String getAuth() {
            return auth;
        }

        public void setAuth(String auth) {
            this.auth = auth;
        }
    }
}
