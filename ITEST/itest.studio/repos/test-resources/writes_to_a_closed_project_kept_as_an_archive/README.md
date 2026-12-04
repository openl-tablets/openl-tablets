# Files of a Closed Project Kept as an Archive

A design repository without folders, such as the JDBC one, keeps each project as one archive. A file written to a
closed project is committed at once: each write is a commit of the whole archive, with the file added, replaced or
deleted in it.

- A file uploaded to the closed project is listed and read back.
- Its content replaced is read back.
- The file deleted is gone, and the other files stay.

The JDBC repository numbers the revisions of all its projects with one sequence, and other suites expect the numbers
their projects get. The suite is named to run after them, so its commits do not shift those numbers.
