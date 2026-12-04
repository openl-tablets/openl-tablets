package org.openl.rules.repository.api;

import java.nio.file.Path;
import java.util.Date;
import java.util.HashMap;
import java.util.Map;

import lombok.Getter;
import lombok.Setter;

/**
 * @author Yury Molchan
 */
public class FileData {
    /**
     * If file size cannot be determined in some rare cases this constant should be used.
     */
    public static final long UNDEFINED_SIZE = -1;

    @Setter
    /**
     * The full path of the file from the root folder. The path MUST not start from the '/' symbol. The allowed folder
     * separator is '/' symbol.
     *
     * The full path name from the root folder.
     */
    @Getter
    private String name;
    @Setter
    /**
     * The file size in bytes. The size of the deleted file is undefined, but can be equals to the size of the deleted
     * file.
     *
     * The file size.
     */
    @Getter
    private long size = UNDEFINED_SIZE;
    @Setter
    /**
     * The author of the last modification. Can be empty.
     *
     * The author of the last modification.
     */
    @Getter
    private UserInfo author;
    @Setter
    /**
     * The comment for the file. Can be empty.
     *
     * The file comment.
     */
    @Getter
    private String comment;
    @Setter
    /**
     * The last modification time. This value is get from the repository system.
     * <p>
     * Cannot be modified from the client side.
     *
     * The time the file was last modified.
     */
    @Getter
    private Date modifiedAt;
    @Setter
    /**
     * The version of the file. This value is get from the repository system. The latest file in the history MUST have
     * the latest modification time.
     * <p>
     * Can be empty. Cannot be modified from the client side.
     *
     * The version (revision) of the file.
     */
    @Getter
    private String version;
    @Setter
    /**
     * The mark that the file was deleted. This value is get from the repository system.
     * <p>
     * Cannot be modified from the client side.
     *
     * True if the file was deleted.
     */
    @Getter
    private boolean deleted;
    @Setter
    /**
     * Branch where the file can be found. If repository does not support branching, it will be null.
     *
     * Branch name
     */
    @Getter
    private String branch;
    @Setter
    /**
     * The id of the content of the file, such as a hash: two revisions with one id hold the same content.
     *
     * <p>A file has one when the repository supports unique file ids. A folder of a Git repository has the id of its
     * tree, so two revisions of a project hold it alike when their ids are equal; a folder of another repository has
     * none.
     *
     * The id, or {@code null} when the repository gives none
     */
    @Getter
    private String uniqueId;
    @Setter
    @Getter
    private Path path;
    @Setter
    @Getter
    private boolean technicalRevision;
    @Getter
    private final Map<Class<? extends AdditionalData>, AdditionalData> additionalData = new HashMap<>();

    public void addAdditionalData(AdditionalData data) {
        if (data != null) {
            additionalData.put(data.getClass(), data);
        }
    }

    @SuppressWarnings("unchecked")
    public <T extends AdditionalData> T getAdditionalData(Class<T> key) {
        return (T) additionalData.get(key);
    }
}
