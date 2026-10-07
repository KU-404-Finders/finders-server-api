class ServiceError(Exception):
    def __init__(self, code, message, status_code=503):
        super().__init__(message)
        self.code = code
        self.message = message
        self.status_code = status_code


class ModelUnavailableError(ServiceError):
    def __init__(self, message):
        super().__init__("MODEL_UNAVAILABLE", message)


class InvalidInputError(ServiceError):
    def __init__(self, code, message):
        super().__init__(code, message, 422)


class UnsupportedMediaError(ServiceError):
    def __init__(self, message):
        super().__init__("UNSUPPORTED_MEDIA_TYPE", message, 415)


class PayloadTooLargeError(ServiceError):
    def __init__(self, message):
        super().__init__("REQUEST_TOO_LARGE", message, 413)
