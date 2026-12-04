# Roles Add Up, and Delete Is Asked One Level Up

The roles of a user on a project and on its Design repository add up: a role on the project never takes away what the
role on the repository grants. Delete on a project deletes what is inside it, not the project: deleting the project
takes Delete on its repository. The creator of a project, who deletes it with Delete on the project, is covered by
`EPBDS-14733`.

- A Contributor of the repository with the Viewer role on the project still opens the project, adds a file, deletes
  it and saves each change.
- A Viewer of the repository with the Contributor role on the project does the same, but may not delete the project.
- A Contributor of the repository deletes the project.
