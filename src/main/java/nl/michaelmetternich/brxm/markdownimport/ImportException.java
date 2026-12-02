package nl.michaelmetternich.brxm.markdownimport;

/** A request problem with an HTTP status and a stable error code. */
public class ImportException extends RuntimeException {

    private final int status;
    private final String code;
    private final String field;

    public ImportException(int status, String code, String message) {
        this(status, code, message, null);
    }

    public ImportException(int status, String code, String message, String field) {
        super(message);
        this.status = status;
        this.code = code;
        this.field = field;
    }

    public int status() {
        return status;
    }

    public String code() {
        return code;
    }

    /** The front matter key or request field the problem is about; may be null. */
    public String field() {
        return field;
    }

    public static ImportException badRequest(String code, String message) {
        return new ImportException(400, code, message);
    }

    public static ImportException badRequest(String code, String message, String field) {
        return new ImportException(400, code, message, field);
    }
}
