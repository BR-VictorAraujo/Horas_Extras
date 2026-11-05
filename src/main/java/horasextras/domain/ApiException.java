package horasextras.domain;

import java.util.LinkedHashMap;
import java.util.Map;

/** Erro de negócio com status HTTP correspondente e, opcionalmente, erros por campo. */
public class ApiException extends RuntimeException {
    public final int status;
    public final Map<String, String> fieldErrors;

    public ApiException(int status, String message) {
        this(status, message, Map.of());
    }

    public ApiException(int status, String message, Map<String, String> fieldErrors) {
        super(message);
        this.status = status;
        this.fieldErrors = fieldErrors;
    }

    public static ApiException notFound(String what) {
        return new ApiException(404, what + " não encontrado(a).");
    }

    public static ApiException forbidden() {
        return new ApiException(403, "Você não tem permissão para esta operação.");
    }

    public static ApiException badRequest(String message) {
        return new ApiException(400, message);
    }

    /** Acumula erros de validação por campo e lança tudo de uma vez. */
    public static final class Errors {
        private final Map<String, String> map = new LinkedHashMap<>();

        public Errors add(String field, String message) {
            map.putIfAbsent(field, message);
            return this;
        }

        public boolean has(String field) { return map.containsKey(field); }

        public boolean isEmpty() { return map.isEmpty(); }

        public void throwIfAny() {
            if (!map.isEmpty()) {
                String first = map.values().iterator().next();
                throw new ApiException(422, map.size() == 1 ? first : "Verifique os campos destacados.", map);
            }
        }
    }
}
