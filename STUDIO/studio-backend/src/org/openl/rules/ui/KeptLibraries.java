package org.openl.rules.ui;

/** The libraries of a compiled project that are kept open for a trace, see {@link ProjectModel#keepLibraries()}. */
public interface KeptLibraries {

    /**
     * Whether the libraries are still open. They are closed before the trace ends when the files of the project are
     * about to be changed or removed.
     */
    boolean areOpen();

    /** Lets the libraries be closed. To call it again does nothing. */
    void release();
}
