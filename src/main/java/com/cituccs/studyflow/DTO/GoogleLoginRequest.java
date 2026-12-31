package com.cituccs.studyflow.DTO;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;

/**
 * Accepts either a Google Identity Services ID token (`credential`) or a Google OAuth2
 * access token (`accessToken`) returned by a custom "Continue with Google" popup button.
 */
@JsonIgnoreProperties(ignoreUnknown = true)
public class GoogleLoginRequest {

    private String credential;
    private String accessToken;

    public GoogleLoginRequest() {}

    public String getCredential() {
        return credential;
    }

    public void setCredential(String credential) {
        this.credential = credential;
    }

    public String getAccessToken() {
        return accessToken;
    }

    public void setAccessToken(String accessToken) {
        this.accessToken = accessToken;
    }
}
