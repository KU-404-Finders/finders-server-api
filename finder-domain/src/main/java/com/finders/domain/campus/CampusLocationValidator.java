package com.finders.domain.campus;

import com.finders.common.dto.founditem.FoundItemLocationRequest;
import com.finders.common.enums.FoundLocationType;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

@Component
@RequiredArgsConstructor
public class CampusLocationValidator {

    private final CampusBuildingRegistry campusBuildingRegistry;

    public void validate(FoundItemLocationRequest location) {
        if (location.getType() == FoundLocationType.INDOOR) {
            validateIndoorSpot(location.getBuildingName(), location.getFloor());
            return;
        }
        validateOutdoorCoordinate(location.getLatitude(), location.getLongitude());
    }

    /** 건물명·층수가 캠퍼스 데이터와 일치하는지 검증합니다. (분실·습득 공통) */
    public void validateIndoorSpot(String buildingName, Integer floor) {
        if (buildingName == null || buildingName.isBlank()) {
            throw new IllegalArgumentException("건물명은 필수입니다.");
        }
        if (floor == null) {
            throw new IllegalArgumentException("층수는 필수입니다.");
        }
        if (floor == 0) {
            throw new IllegalArgumentException("층수는 0일 수 없습니다.");
        }

        CampusBuilding building = campusBuildingRegistry.findByName(buildingName)
                .orElseThrow(() -> new IllegalArgumentException("등록되지 않은 건물명입니다: " + buildingName));

        if (!building.isValidFloor(floor)) {
            throw new IllegalArgumentException(
                    "해당 건물에서 허용되지 않는 층수입니다. (허용: " + building.describeAllowedFloors() + ")"
            );
        }
    }

    /** 위·경도가 캠퍼스 boundary 안인지 검증합니다. (분실·습득 공통) */
    public void validateOutdoorCoordinate(double latitude, double longitude) {
        if (!campusBuildingRegistry.isInsideCampus(latitude, longitude)) {
            throw new IllegalArgumentException("위치는 건국대학교 서울캠퍼스 경계 안에 있어야 합니다.");
        }
    }
}
