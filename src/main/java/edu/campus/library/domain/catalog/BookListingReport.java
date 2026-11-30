package edu.campus.library.domain.catalog;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.List;

/**
 * Visitor: flat list of every book with its section path (used by the web API).
 * Added as a new class only — the catalogue classes did not change.
 */
public class BookListingReport implements CatalogVisitor<List<CatalogEntry>> {
    private final List<CatalogEntry> entries = new ArrayList<>();
    private final Deque<String> path = new ArrayDeque<>();
    private boolean root = true;

    @Override
    public List<CatalogEntry> visitBook(Book book) {
        entries.add(new CatalogEntry(book, String.join("/", path)));
        return entries;
    }

    @Override
    public List<CatalogEntry> visitSection(Section section) {
        boolean isRoot = root;
        root = false;
        if (!isRoot) {
            path.addLast(section.name());
        }
        section.children().forEach(c -> c.accept(this));
        if (!isRoot) {
            path.removeLast();
        }
        return entries;
    }
}
