package com.thub.outpost.support;

import com.thub.outpost.partner.entity.Partner;
import java.util.UUID;

/**
 * Test Data Builder for {@link Partner}. The default name is random, so two partners built in one test never clash
 * on the unique name by accident. build() returns an unsaved entity.
 */
public final class PartnerBuilder {

    private String name = "Partner " + UUID.randomUUID();
    private String logoUrl;
    private String website;
    private int sortOrder;
    private boolean featured;

    private PartnerBuilder() {
    }

    public static PartnerBuilder aPartner() {
        return new PartnerBuilder();
    }

    public PartnerBuilder named(String name) {
        this.name = name;
        return this;
    }

    public PartnerBuilder withLogoUrl(String logoUrl) {
        this.logoUrl = logoUrl;
        return this;
    }

    public PartnerBuilder withWebsite(String website) {
        this.website = website;
        return this;
    }

    public PartnerBuilder withSortOrder(int sortOrder) {
        this.sortOrder = sortOrder;
        return this;
    }

    public PartnerBuilder featured() {
        this.featured = true;
        return this;
    }

    public Partner build() {
        Partner partner = new Partner(name);
        partner.update(name, logoUrl, website, sortOrder);
        if (featured) {
            partner.feature();
        }
        return partner;
    }
}
