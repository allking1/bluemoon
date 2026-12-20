package com.project.bluemoon.residency.controller;

import com.project.bluemoon.residency.dto.response.MyUnitResponse;
import com.project.bluemoon.residency.service.MyUnitService;
import java.util.List;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * Endpoint cho cư dân (USER) xem căn hộ của chính mình.
 * Chủ sở hữu chỉ được trả về khi chính người xem là chủ sở hữu hiện hành.
 * Đặt tại {@code residency} để giữ đúng thứ tự tầng {@code residency -> property.api}.
 */
@RestController
@RequestMapping("/api/v1/units/my")
public class MyUnitController {

    private final MyUnitService myUnitService;

    public MyUnitController(MyUnitService myUnitService) {
        this.myUnitService = myUnitService;
    }

    @GetMapping
    public ResponseEntity<List<MyUnitResponse>> listMyUnits() {
        return ResponseEntity.ok(myUnitService.listMyUnits());
    }

    @GetMapping("/{unitId}")
    public ResponseEntity<MyUnitResponse> getMyUnit(@PathVariable long unitId) {
        return ResponseEntity.ok(myUnitService.getMyUnit(unitId));
    }
}
