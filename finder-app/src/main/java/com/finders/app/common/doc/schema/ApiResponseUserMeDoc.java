package com.finders.app.common.doc.schema;

import io.swagger.v3.oas.annotations.media.Schema;

@Schema(name = "ApiResponseUserMe", description = "ApiResponse<UserMeData>")
public class ApiResponseUserMeDoc {

    public boolean success;
    public String message;

    @Schema(implementation = UserMeDataDoc.class)
    public UserMeDataDoc data;

    public Object errors;
}
