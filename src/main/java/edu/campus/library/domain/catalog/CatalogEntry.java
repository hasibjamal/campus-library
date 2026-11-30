package edu.campus.library.domain.catalog;

/** A book together with the path of the section it sits in, e.g. "Science/Computing". */
public record CatalogEntry(Book book, String sectionPath) {
}
