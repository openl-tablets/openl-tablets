-- The identity of a secured object is the path of a project in its repository, which may be longer than an index of
-- MySQL holds: 3072 bytes, 766 characters of utf8mb4 beside the class. The identity is kept in full, unique by its
-- hash, and found by an index of its beginning. It is compared as written, as a repository compares its paths.

-- The foreign key of the class keeps an index while the unique key is built anew
ALTER TABLE acl_object_identity ADD KEY ix_acl_object_identity_class (object_id_class);
ALTER TABLE acl_object_identity DROP INDEX uk_acl_object_identity;

ALTER TABLE acl_object_identity
    MODIFY object_id_identity MEDIUMTEXT CHARACTER SET utf8mb4 COLLATE utf8mb4_bin NOT NULL;
ALTER TABLE acl_object_identity
    ADD COLUMN object_id_hash BINARY(32) AS (UNHEX(SHA2(object_id_identity, 256))) STORED NOT NULL;
ALTER TABLE acl_object_identity
    ADD UNIQUE KEY uk_acl_object_identity (object_id_class, object_id_hash),
    ADD KEY ix_acl_object_identity (object_id_identity(255));

ALTER TABLE acl_object_identity DROP INDEX ix_acl_object_identity_class;
