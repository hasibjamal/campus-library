package edu.campus.library.domain.catalog;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.stream.Stream;

/** Composite node of the catalogue: a section that contains sub-sections and books. */
public final class Section implements CatalogComponent {
    private static final long serialVersionUID = 1L;

    private final String name;
    private final ArrayList<CatalogComponent> children = new ArrayList<>();

    public Section(String name) {
        this.name = Objects.requireNonNull(name);
    }

    @Override
    public String name() {
        return name;
    }

    public Section add(CatalogComponent child) {
        children.add(Objects.requireNonNull(child));
        return this;
    }

    public List<CatalogComponent> children() {
        return Collections.unmodifiableList(children);
    }

    /** Finds a direct child section by name. */
    public Optional<Section> subSection(String sectionName) {
        return children.stream()
                .filter(Section.class::isInstance)
                .map(Section.class::cast)
                .filter(s -> s.name.equalsIgnoreCase(sectionName))
                .findFirst();
    }

    /** Removes a book anywhere below this section. Returns false if it was not found. */
    public boolean removeBook(String bookId) {
        if (children.removeIf(c -> c instanceof Book b && b.id().equals(bookId))) {
            return true;
        }
        for (CatalogComponent c : children) {
            if (c instanceof Section s && s.removeBook(bookId)) {
                return true;
            }
        }
        return false;
    }

    /** Replaces the book with the same id, keeping its place. Returns false if not found. */
    public boolean replaceBook(Book updated) {
        for (int i = 0; i < children.size(); i++) {
            CatalogComponent c = children.get(i);
            if (c instanceof Book b && b.id().equals(updated.id())) {
                children.set(i, updated);
                return true;
            }
            if (c instanceof Section s && s.replaceBook(updated)) {
                return true;
            }
        }
        return false;
    }

    public Optional<Book> findBook(String bookId) {
        return books().filter(b -> b.id().equals(bookId)).findFirst();
    }

    @Override
    public Stream<Book> books() {
        return children.stream().flatMap(CatalogComponent::books);
    }

    @Override
    public <R> R accept(CatalogVisitor<R> visitor) {
        return visitor.visitSection(this);
    }
}
