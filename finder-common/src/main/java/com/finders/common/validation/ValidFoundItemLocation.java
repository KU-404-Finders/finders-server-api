package com.finders.common.validation;

import jakarta.validation.Constraint;
import jakarta.validation.Payload;

import java.lang.annotation.*;

@Documented
@Constraint(validatedBy = FoundItemLocationValidator.class)
@Target({ElementType.TYPE})   // 클래스(타입)에 붙인다
@Retention(RetentionPolicy.RUNTIME)
public @interface ValidFoundItemLocation {

    String message() default "위치 정보가 올바르지 않습니다.";

    Class<?>[] groups() default {};

    Class<? extends Payload>[] payload() default {};

}
