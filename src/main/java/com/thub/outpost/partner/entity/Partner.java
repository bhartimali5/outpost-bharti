package com.thub.outpost.partner.entity;

import com.thub.outpost.common.Auditable;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.util.UUID;

/**
 * A company that offers Benefits to founders (spec p.6-7). Entered by T-Hub in V1.
 *
 * equals/hashCode follow the same id-based pattern as Grant (no Lombok @Data on entities).
 */
@Entity
@Table(name = "partner")
public class Partner extends Auditable {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;

    @Column(nullable = false)
    private String name;

    @Column(name = "logo_url")
    private String logoUrl;

    private String website;

    @Column(nullable = false)
    private boolean featured = false;

    @Column(name = "sort_order", nullable = false)
    private int sortOrder;

    protected Partner() {
        // required by JPA
    }

    public Partner(String name) {
        this.name = name;
    }

    public UUID getId() {
        return id;
    }

    public String getName() {
        return name;
    }

    public String getLogoUrl() {
        return logoUrl;
    }

    public String getWebsite() {
        return website;
    }

    public boolean isFeatured() {
        return featured;
    }

    public int getSortOrder() {
        return sortOrder;
    }

    /** Overwrites the content fields (PUT). Whether the partner is featured changes only through feature/unfeature. */
    public void update(String name, String logoUrl, String website, int sortOrder) {
        this.name = name;
        this.logoUrl = logoUrl;
        this.website = website;
        this.sortOrder = sortOrder;
    }

    public void feature() {
        this.featured = true;
    }

    public void unfeature() {
        this.featured = false;
    }

    @Override
    public boolean equals(Object o) {
        if (this == o) {
            return true;
        }
        return o instanceof Partner other && getId() != null && getId().equals(other.getId());
    }

    @Override
    public int hashCode() {
        return Partner.class.hashCode();
    }
}
