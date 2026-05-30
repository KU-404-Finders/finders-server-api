package com.finders.common.validation;

import com.finders.common.dto.lostitem.LostItemCreateRequest;
import com.finders.common.dto.lostitem.LostItemUpdateRequest;
import jakarta.validation.ConstraintValidator;
import jakarta.validation.ConstraintValidatorContext;

import java.util.List;

public class LostItemLocationsValidator implements ConstraintValidator<ValidLostItemLocations, Object> {

    @Override
    public boolean isValid(Object value, ConstraintValidatorContext context) {
        if (value == null) {
            return true;
        }

        List<?> indoor;
        List<?> outdoor;

        if (value instanceof LostItemCreateRequest create) {
            indoor = create.getIndoorSpots();
            outdoor = create.getOutdoorPoints();
        } else if (value instanceof LostItemUpdateRequest update) {
            indoor = update.getIndoorSpots();
            outdoor = update.getOutdoorPoints();
        } else {
            return true;
        }

        context.disableDefaultConstraintViolation();

        boolean hasIndoor = indoor != null && !indoor.isEmpty();
        boolean hasOutdoor = outdoor != null && !outdoor.isEmpty();

        if (!hasIndoor && !hasOutdoor) {
            context.buildConstraintViolationWithTemplate(
                            "건물 내 위치 또는 실외 경로 점 중 최소 1개 이상 필요합니다."
                    )
                    .addPropertyNode("indoorSpots")
                    .addConstraintViolation();
            return false;
        }

        return true;
    }
}
