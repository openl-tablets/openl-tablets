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
@Getter
public class FileData {
    /**
     * If file size cannot be determined in some rare cases this constant should be used.
     */
    public static final long UNDEFINED_SIZE = -1;

    /**
     * The full path of the file from the root folder. The path MUST not start from the '/' symbol. The allowed folder
     * separator is '/' symbol.
     *
     * The full path name from the root folder.
     */
    @Setter
    private String name;
    /**
     * The file size in bytes. The size of the deleted file is undefined, but can be equals to the size of the deleted
     * file.
     *
     * The file size.
     */
    @Setter
    private long size = UNDEFINED_SIZE;
    /**
     * The author of the last modification. Can be empty.
     *
     * The author of the last modification.
     */
    @Setter
    private UserInfo author;
    /**
     * The comment for the file. Can be empty.
     *
     * The file comment.
     */
    @Setter
    private String comment;
    /**
     * The last modification time. This value is get from the repository system.
     * <p>
     * Cannot be modified from the client side.
     *
     * The time the file was last modified.
     */
    @Setter
    private Date modifiedAt;
    /**
     * The version of the file. This value is get from the repository system. The latest file in the history MUST have
     * the latest modification time.
     * <p>
     * Can be empty. Cannot be modified from the client side.
     *
     * The version (revision) of the file.
     */
    @Setter
    private String version;
    /**
     * The mark that the file was deleted. This value is get from the repository system.
     * <p>
     * Cannot be modified from the client side.
     *
     * True if the file was deleted.
     */
    @Setter
    private boolean deleted;
    /**
     * Branch where the file can be found. If repository does not support branching, it will be null.
     *
     * Branch name
     */
    @Setter
    private String branch;
    /**
     * The id of the content of the file, such as a hash: two revisions with one id hold the same content.
     *
     * <p>A file has one when the repository supports unique file ids. A folder of a Git repository has the id of its
     * tree, so two revisions of a project hold it alike when their ids are equal; a folder of another repository has
     * none.
     *
     * The id, or {@code null} when the repository gives none
     */
    @Setter
    private String uniqueId;
    @Setter
    private Path path;
    @Setter
    private boolean technicalRevision;
    private final Map<Class<? extends AdditionalData>, AdditionalData> additionalData = new HashMap<>();

    /**
     * A copy of this data under another name. It tells everything else that this data has already read, and this
     * data stays as it is.
     *
     * <p>A data of a repository that reads its fields on demand is not read for the copy: the fields it has not
     * read yet are empty in the copy.
     *
     * @param name the full path of the copy
     */
    public FileData renamed(String name) {
        var copy = new FileData();
        copy.name = name;
        copy.size = size;
        copy.author = author;
        copy.comment = comment;
        copy.modifiedAt = modifiedAt;
        copy.version = version;
        copy.deleted = deleted;
        copy.branch = branch;
        copy.uniqueId = uniqueId;
        copy.path = path;
        copy.technicalRevision = technicalRevision;
        copy.additionalData.putAll(additionalData);
        return copy;
    }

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
