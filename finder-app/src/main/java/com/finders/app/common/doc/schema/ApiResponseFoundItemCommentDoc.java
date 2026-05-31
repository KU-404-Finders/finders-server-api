package com.finders.app.common.doc.schema;

import com.finders.common.dto.founditem.FoundItemCommentResponse;
import io.swagger.v3.oas.annotations.media.Schema;

@Schema(name = "ApiResponseFoundItemComment", description = "ApiResponse<FoundItemCommentResponse>")
public class ApiResponseFoundItemCommentDoc {

    public boolean success;
    public String message;

    @Schema(implementation = FoundItemCommentResponse.class)
    public FoundItemCommentResponse data;

    public Object errors;
}