package com.project.bluemoon.shared.time;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.time.Clock;
import java.time.ZoneId;
import java.time.ZoneOffset;

import static org.junit.jupiter.api.Assertions.*;

class TimeConfigurationTest {

    @Test
    @DisplayName("Hằng số múi giờ là Asia/Ho_Chi_Minh")
    void testBusinessZoneConstant() {
        assertEquals("Asia/Ho_Chi_Minh", TimeConstants.BUSINESS_ZONE_ID);
        assertEquals(ZoneId.of("Asia/Ho_Chi_Minh"), TimeConstants.BUSINESS_ZONE);
        assertEquals(TimeConstants.BUSINESS_ZONE, TimeConfiguration.BUSINESS_ZONE);
        assertEquals(TimeConstants.BUSINESS_ZONE_ID, TimeConfiguration.BUSINESS_ZONE_ID);
    }

    @Test
    @DisplayName("TimeConfiguration khởi tạo bean Clock chuẩn UTC")
    void testClockBean() {
        TimeConfiguration config = new TimeConfiguration();
        Clock clock = config.clock();

        assertNotNull(clock);
        assertEquals(ZoneOffset.UTC, clock.getZone());
    }
}
