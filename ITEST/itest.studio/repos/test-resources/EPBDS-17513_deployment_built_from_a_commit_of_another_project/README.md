# The design revision of a deployment is a revision of its own project

The project that is deployed and another project are created one right after the other in one Git repository, so the
head of the branch is a commit of the other project. The deployment names the revision that created the deployed
project, both while that revision holds its latest content and after the project has changed.
