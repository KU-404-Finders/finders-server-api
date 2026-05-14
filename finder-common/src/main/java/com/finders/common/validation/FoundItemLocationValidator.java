package com.finders.common.validation;

import com.finders.common.dto.founditem.FoundItemLocationRequest;
import jakarta.validation.ConstraintValidator;
import jakarta.validation.ConstraintValidatorContext;

public class FoundItemLocationValidator implements ConstraintValidator<ValidFoundItemLocation, FoundItemLocationRequest> {

    @Override
    public boolean isValid(FoundItemLocationRequest location, ConstraintValidatorContext context) {
        if (location == null || location.getType() == null) {
            return true; // type null은 @NotNull이 처리
        }

        context.disableDefaultConstraintViolation();

        return switch (location.getType()) {
            case INDOOR -> validateIndoor(location, context);
            case OUTDOOR -> validateOutdoor(location, context);
        };
    }

    private boolean validateIndoor(FoundItemLocationRequest location, ConstraintValidatorContext context) {
        boolean valid = true;

        if (isBlank(location.getBuildingName())) {
            addViolation(context, "buildingName", "건물명은 필수입니다.");
            valid = false;
        }
        if (location.getFloor() == null) {
            addViolation(context, "floor", "층수는 필수입니다.");
            valid = false;
        } else if (location.getFloor() == 0) {
            addViolation(context, "floor", "층수는 0일 수 없습니다.");
            valid = false;
        }
        if (location.getLatitude() != null || location.getLongitude() != null) {
            addViolation(context, "latitude", "실내 위치에는 위·경도를 포함할 수 없습니다.");
            valid = false;
        }
        return valid;
    }

    private boolean validateOutdoor(FoundItemLocationRequest location, ConstraintValidatorContext context) {
        boolean valid = true;

        if (location.getLatitude() == null) {
            addViolation(context, "latitude", "위도는 필수입니다.");
            valid = false;
        }
        if (location.getLongitude() == null) {
            addViolation(context, "longitude", "경도는 필수입니다.");
            valid = false;
        }
        if (!isBlank(location.getBuildingName()) || location.getFloor() != null) {
            addViolation(context, "buildingName", "실외 위치에는 건물명·층수를 포함할 수 없습니다.");
            valid = false;
        }
        return valid;
    }

    private void addViolation(ConstraintValidatorContext context, String field, String message) {
        context.buildConstraintViolationWithTemplate(message)
                .addPropertyNode(field)
                .addConstraintViolation();
    }

    private boolean isBlank(String value) {
        return value == null || value.isBlank();
    }

}
