package bml.editor;

import java.util.Map;

/**
 * One request to a route.
 *
 * @param route the route's name, as declared
 * @param query the query parameters, decoded (the first value of each name)
 * @param body  the body as UTF-8 text: JSON for a POST, {@code ""} for a GET. The framework doesn't
 *              parse it.
 */
public record Request(String route, Map<String, String> query, String body) {
    public Request {
        query = Map.copyOf(query);
        body = body == null ? "" : body;
    }

    /** A query parameter, or {@code null}. */
    public String param(String name) {
        return query.get(name);
    }
}
