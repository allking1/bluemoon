package com.project.bluemoon.shared.time;

import java.time.ZoneId;

public final class TimeConstants {

    private TimeConstants() {}

    public static final String BUSINESS_ZONE_ID = "Asia/Ho_Chi_Minh";
    public static final ZoneId BUSINESS_ZONE = ZoneId.of(BUSINESS_ZONE_ID);
}
