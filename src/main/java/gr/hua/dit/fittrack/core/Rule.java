package gr.hua.dit.fittrack.core;

/** Map to a structured HTTP error in the team's controller advice. */
public class Rule extends RuntimeException {
    public final int status;
    public Rule(int status, String code) {
        super(code);
        this.status = status;
    }
    static void require(boolean ok, int status, String code) {
        if (!ok) throw new Rule(status, code);
    }
    static String text(String value, int max) {
        require(value != null && !value.isBlank() && value.length() <= max, 400, "INVALID_TEXT");
        return value.trim();
    }
}
