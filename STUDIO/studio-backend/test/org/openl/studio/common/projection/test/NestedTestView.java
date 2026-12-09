package org.openl.studio.common.projection.test;

/**
 * Response DTO used by the field projection tests: its owner holds a contact, two levels below the projection root.
 *
 * @param owner the owner, holding a contact of its own
 */
public record NestedTestView(String id, Owner owner) {

    /**
     * @param login   a field of the owner itself
     * @param contact a nested object of the owner
     */
    public record Owner(String login, Contact contact) {
    }

    /**
     * @param phone a field to select
     * @param email a field a sub-selection leaves out
     */
    public record Contact(String phone, String email) {
    }
}
