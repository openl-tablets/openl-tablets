# EPBDS-17524 — a second project in the same folder

The path of a new project from files, from a template or from a copy names the parent folder. The path of an archive
names the folder of the project itself. The checks used the path as the folder of the project for every source. So they
refused every project except the first one of a folder, with "the project with such path already exists".

`itest.env` names the folder and the projects. The suite captures the ids from the responses.

`010-setup` creates the first project from a template. This also creates the folder.

`020-more-projects-in-the-folder` creates a project from a template and a copy in the same folder. It reads the path of
each of them.

`030-the-folder-of-another-project` creates a project from a template and a copy in the folder of the first project.
OpenL Studio still refuses both.

`040-overwrite-with-a-template` sends `overwrite=true` with the name and the folder of the first project. Only an
archive overwrites a project, so OpenL Studio refuses the request.

`999-tierdown` erases the three projects.
