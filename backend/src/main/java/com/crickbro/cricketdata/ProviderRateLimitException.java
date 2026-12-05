package com.crickbro.cricketdata;

public class ProviderRateLimitException extends ProviderException {
    public ProviderRateLimitException(String message) {
        super(message, 429);
    }
}
