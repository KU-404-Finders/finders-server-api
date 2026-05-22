package com.finders.app.common.doc.schema;

import io.swagger.v3.oas.annotations.media.Schema;

@Schema(name = "ApiResponseVoid", description = "data 없음 (Void)")
public class ApiResponseVoidDoc {

    @Schema(description = "성공 여부", example = "true")
    public boolean success;

    @Schema(description = "메시지")
    public String message;

    @Schema(description = "성공 시 데이터 (없으면 null)")
    public Object data;

    @Schema(description = "검증 오류 등 (실패 시)")
    public Object errors;
}
