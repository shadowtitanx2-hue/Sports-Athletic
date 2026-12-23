export class ApiError extends Error {
  readonly statusCode: number;
  readonly code: string;
  readonly details?: unknown;

  constructor(statusCode: number, code: string, message: string, details?: unknown) {
    super(message);
    this.statusCode = statusCode;
    this.code = code;
    this.details = details;
  }
}

export const Errors = {
  unauthorized: (code = 'UNAUTHENTICATED', message = 'Token de autenticación requerido o inválido.') =>
    new ApiError(401, code, message),
  forbidden: (code = 'FORBIDDEN', message = 'No tienes permisos para realizar esta operación.') =>
    new ApiError(403, code, message),
  notFound: (message = 'Recurso no encontrado.') =>
    new ApiError(404, 'NOT_FOUND', message),
  badRequest: (code = 'VALIDATION_ERROR', message = 'Solicitud inválida.', details?: unknown) =>
    new ApiError(400, code, message, details),
  conflict: (code = 'CONFLICT', message = 'Conflicto de estado o concurrencia.') =>
    new ApiError(409, code, message),
  tooManyRequests: (message = 'Demasiadas solicitudes. Intenta nuevamente más tarde.') =>
    new ApiError(429, 'RATE_LIMITED', message),
  serviceDisabled: (code: string, message: string) =>
    new ApiError(403, code, message),
};
