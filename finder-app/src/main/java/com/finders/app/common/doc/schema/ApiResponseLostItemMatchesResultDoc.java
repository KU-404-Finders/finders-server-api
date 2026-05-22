package com.finders.app.common.doc.schema;

import com.finders.common.dto.match.LostItemMatchesResult;
import io.swagger.v3.oas.annotations.media.Schema;

@Schema(name = "ApiResponseLostItemMatchesResult", description = "ApiResponse<LostItemMatchesResult>")
public class ApiResponseLostItemMatchesResultDoc {

    public boolean success;
    public String message;

    @Schema(implementation = LostItemMatchesResult.class)
    public LostItemMatchesResult data;

    public Object errors;
}
