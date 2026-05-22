package com.finders.app.common.doc.schema;

import com.finders.common.dto.LoginResponse;
import io.swagger.v3.oas.annotations.media.Schema;

@Schema(name = "ApiResponseLoginResponse", description = "ApiResponse<LoginResponse>")
public class ApiResponseLoginResponseDoc {

    public boolean success;
    public String message;

    @Schema(implementation = LoginResponse.class)
    public LoginResponse data;

    public Object errors;
}
