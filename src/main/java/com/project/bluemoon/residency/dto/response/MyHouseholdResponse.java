package com.project.bluemoon.residency.dto.response;

import com.project.bluemoon.residency.entity.MemberRole;
import java.util.List;

public record MyHouseholdResponse(
        boolean inHousehold,
        HouseholdResponse household,
        Long myMembershipId,
        MemberRole myRole,
        List<MyHouseholdMemberResponse> members,
        MyHouseholdOccupancyResponse currentOccupancy) {

    public static MyHouseholdResponse notInHousehold() {
        return new MyHouseholdResponse(false, null, null, null, List.of(), null);
    }
}
