package com.crickbro.analytics;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.stereotype.Component;

/**
 * Configurable over-bucket boundaries for limited-overs and Test analytical phases.
 * Test buckets are analytical over ranges only (not official new-ball events).
 */
@Component
@ConfigurationProperties(prefix = "crickbro.analytics.phases")
public class PhaseAnalyticsProperties {

    private int t20PowerplayEndOver = 5;
    private int t20MiddleEndOver = 14;

    private int odiPowerplayEndOver = 9;
    private int odiMiddleEndOver = 39;

    private int testOpeningEndOver = 29;
    private int testMiddleEndOver = 79;

    public int getT20PowerplayEndOver() {
        return t20PowerplayEndOver;
    }

    public void setT20PowerplayEndOver(int t20PowerplayEndOver) {
        this.t20PowerplayEndOver = t20PowerplayEndOver;
    }

    public int getT20MiddleEndOver() {
        return t20MiddleEndOver;
    }

    public void setT20MiddleEndOver(int t20MiddleEndOver) {
        this.t20MiddleEndOver = t20MiddleEndOver;
    }

    public int getOdiPowerplayEndOver() {
        return odiPowerplayEndOver;
    }

    public void setOdiPowerplayEndOver(int odiPowerplayEndOver) {
        this.odiPowerplayEndOver = odiPowerplayEndOver;
    }

    public int getOdiMiddleEndOver() {
        return odiMiddleEndOver;
    }

    public void setOdiMiddleEndOver(int odiMiddleEndOver) {
        this.odiMiddleEndOver = odiMiddleEndOver;
    }

    public int getTestOpeningEndOver() {
        return testOpeningEndOver;
    }

    public void setTestOpeningEndOver(int testOpeningEndOver) {
        this.testOpeningEndOver = testOpeningEndOver;
    }

    public int getTestMiddleEndOver() {
        return testMiddleEndOver;
    }

    public void setTestMiddleEndOver(int testMiddleEndOver) {
        this.testMiddleEndOver = testMiddleEndOver;
    }
}
