# A Project Is Not Deleted by Removing Its Files

With **Permit creating and deleting projects** unchecked, no project is deleted. A folder of a design repository is a
project by its `rules.xml`, or by an Excel file right in it while projects are detected by their Excel files: once its
files no longer make it one, the project is gone. The suite turns the option off once a project in the Git design
repository and a project edited in place are created, and turns on **Detect projects by Excel files**, so that
`rules.xml` may be deleted as any other file.

- An opened project with all of its files deleted is not saved: the save is refused and nothing is committed. The
  changes are discarded and the project keeps its files.
- A closed project is written to at once, so a deletion is refused when the files left would not make a project: its
  `rules.xml`, while its workbook is in a subfolder, and its last file.
- The same holds for a project edited in place, whose files are those of the design repository.
