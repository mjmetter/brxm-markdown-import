package nl.michaelmetternich.brxm.markdownimport;

/** The document is being edited by another user. */
public class DocumentInUseException extends Exception {

    private final String holder;

    public DocumentInUseException(String holder) {
        super("Document is being edited by " + holder);
        this.holder = holder;
    }

    public String holder() {
        return holder;
    }
}
