package com.thub.outpost.mentor.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.util.UUID;

/**
 * A topic a mentor can advise on ("Fundraising", "Go-to-market"). The names are a shared vocabulary: names are unique
 * ignoring case, so the expertise multi-select filter (OP-038) offers each topic once.
 *
 * equals/hashCode follow the same id-based pattern as Grant (no Lombok @Data on entities).
 */
@Entity
@Table(name = "expertise_tag")
public class ExpertiseTag {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;

    @Column(nullable = false)
    private String name;

    protected ExpertiseTag() {
        // required by JPA
    }

    public ExpertiseTag(String name) {
        this.name = name;
    }

    public UUID getId() {
        return id;
    }

    public String getName() {
        return name;
    }

    @Override
    public boolean equals(Object o) {
        if (this == o) {
            return true;
        }
        return o instanceof ExpertiseTag other && getId() != null && getId().equals(other.getId());
    }

    @Override
    public int hashCode() {
        return ExpertiseTag.class.hashCode();
    }
}
