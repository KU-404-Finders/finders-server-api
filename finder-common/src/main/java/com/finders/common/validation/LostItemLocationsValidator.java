package com.finders.common.validation;

import com.finders.common.dto.lostitem.LostItemCreateRequest;
import jakarta.validation.ConstraintValidator;
import jakarta.validation.ConstraintValidatorContext;

import java.util.List;

public class LostItemLocationsValidator implements ConstraintValidator<ValidLostItemLocations, LostItemCreateRequest> {

    @Override
    public boolean isValid(LostItemCreateRequest request, ConstraintValidatorContext context) {
        if (request == null) {
            return true;
        }

        context.disableDefaultConstraintViolation();

        List<?> indoor = request.getIndoorSpots();
        List<?> outdoor = request.getOutdoorPoints();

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
