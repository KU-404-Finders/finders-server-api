package com.finders.app.common.doc.schema;

import com.finders.common.dto.match.FoundItemMatchesResult;
import io.swagger.v3.oas.annotations.media.Schema;

@Schema(name = "ApiResponseFoundItemMatchesResult", description = "ApiResponse<FoundItemMatchesResult>")
public class ApiResponseFoundItemMatchesResultDoc {

    public boolean success;
    public String message;

    @Schema(implementation = FoundItemMatchesResult.class)
    public FoundItemMatchesResult data;

    public Object errors;
}
