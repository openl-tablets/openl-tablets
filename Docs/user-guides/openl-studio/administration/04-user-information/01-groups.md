#### Managing Groups

The **Groups** tab is available only in OpenL Studio environments integrated with an external user management system,
such as Active Directory, LDAP, or an SSO provider. In environments without external user management, the **Groups** tab
is hidden and user access is managed directly on each user in the **Users** tab.

Groups registered in OpenL Studio are matched to groups from the external directory. Each group can be granted access to
one or more resources with a specific role.

The following topics are included in this section:

- [Understanding Roles](#understanding-roles)
- [Understanding the Default Group](#understanding-the-default-group)
- [Viewing a List of Groups](#viewing-a-list-of-groups)
- [Inviting a Group](#inviting-a-group)
- [Editing a Group](#editing-a-group)
- [Deleting a Group](#deleting-a-group)

##### Understanding Roles

Instead of selecting individual privileges, access in OpenL Studio is controlled by assigning a **role** to a **resource
**. A resource is either a repository or an individual project within a repository.

The following roles are available:

| Role            | Description                                                                                                                                     | View | Create | Edit | Delete | Manage |
|-----------------|-------------------------------------------------------------------------------------------------------------------------------------------------|:----:|:------:|:----:|:------:|:------:|
| **Viewer**      | Read-only access to the resource. Users can view content, open projects, and run and trace test tables, but cannot make any changes.            |  ✓   |        |      |        |        |
| **Contributor** | Full read and write access to the resource. Users can create, edit, and delete content within the resource, but cannot manage user permissions. |  ✓   |   ✓    |  ✓   |   ✓    |        |
| **Manager**     | Full access including the ability to assign roles to other users and groups on the resources they manage.                                       |  ✓   |   ✓    |  ✓   |   ✓    |   ✓    |

Where the individual permissions that make up each role:

- **View** — Allows viewing and reading the content of the resource, and performing actions that do not alter it.
- **Edit** — Allows modifying and saving changes to the existing content of the resource. This includes updating,
  correcting, and formatting content, but does not permit creating new resources or deleting existing ones.
- **Create** — Allows adding a new **lower-level** resource within the resource. For example, when granted on a
  repository, this permission allows creating new projects in that repository, but does not affect the repository
  itself.
- **Delete** — Allows removing a **lower-level** resource from within the resource. The resource is deleted from the
  system. For example, when granted on a repository, this permission allows deleting projects
  from that repository, but does not affect the repository itself.
- **Manage** — Allows assigning roles to users and groups on the resources the user manages. A Manager does it for a project in the **Management** tab, as described in [Managing Project Access](../../repository-editor.md#managing-project-access).

**Note:** The **Create** and **Delete** permissions are only effective when the **Permit creating and deleting projects** option is enabled in the **Security** tab. When this option is disabled, users cannot create or delete projects
regardless of their assigned role.

**Note:** The **Administrator** designation is separate from the above ACL roles and grants system-wide administrative
access, including the ability to manage users, groups, and global configuration.

**Deploying a project** requires access to two repositories simultaneously: the user must have at least **Viewer**
access on the design repository where the source project resides, and at least **Contributor** access on the target
deployment repository. A Viewer role on the deployment repository alone is not sufficient to perform a deployment.

###### Role Inheritance and Conflict Resolution

Roles can be assigned at two levels: the **repository** level and the **project** level. A role assigned at the
repository level applies to all projects within that repository.

The following rules apply when resolving a user's effective access:

- **Roles add up.** The roles a user has on a project and on its repository combine, and the user gets every permission
  any of them grants. A lower role on a project does not restrict a higher role inherited from the repository.

- **A project-level role extends access to that project only.** A Viewer of the repository who has the Contributor role
  on one project edits that project and only views the other projects of the repository.

- **When a user belongs to multiple groups, the most permissive role applies.** If a user is a member of two groups and
  one group has Viewer access and the other has Contributor access on the same resource, the user effectively has
  Contributor access.

- **The creator of a project gets the Contributor role on it.** The role is listed among the project roles of the user
  and is changed or revoked like any other role.

**Examples:**

| Repository Role | Project Role | Effective Access on the Project                                                  |
|-----------------|--------------|----------------------------------------------------------------------------------|
| Viewer          | Contributor  | **Contributor** — the project role adds Create, Edit and Delete on the project   |
| Contributor     | Viewer       | **Contributor** — the repository role still grants Create, Edit and Delete       |
| Contributor     | *(none)*     | **Contributor** — the repository role is inherited                               |
| *(none)*        | Viewer       | **Viewer** — only the project-level role applies                                 |

Deleting is decided at the level above the deleted resource:

- **Deleting folders and files of a project** takes the **Delete** permission on the project. Folders and files have no
  roles of their own: whoever added them, they are deleted under the role on the project.
- **Deleting a project** takes the **Delete** permission on its repository. The creator of the project can also delete
  it with the **Delete** permission on the project itself, which the Contributor role they get includes.

##### Understanding the Default Group

At the top of both the **Groups** and **Users** tabs, OpenL Studio displays the currently configured **Default Group**
along with an info tooltip.

The Default Group is automatically applied to every user in the system, including users who have not been assigned to
any other group. This means that if the Default Group has access to a resource, all users effectively inherit that
access regardless of their individual group assignments.

To change the Default Group, go to **Security → Default Group** in the administration settings as described
in [Configuring Initial Users](../03-security/07-initial-users.md#configuring-initial-users).

##### Viewing a List of Groups

To view the list of groups, proceed as follows:

1. In the **Administration** panel, select the **Groups** tab.

   The system displays a list of invited groups, including their names, descriptions, and number of members:

   ![](../../images/user-groups-list.png "Groups list in the Groups tab")

   *Groups list in the* **Groups** *tab*

   To find a group, start typing its name in the search field of the top bar, named **Groups** on this page. The list
   is filtered as you type. The search is case-insensitive and matches any part of the name. To reset the filter,
   clear the search field.

   To see the users belonging to a group, click the expand arrow next to the group name. Both directly assigned users
   and users coming from the matched external group are displayed. Hovering over a username displays the user's full
   name.

   By default, 10 groups are displayed per page. To change the number of displayed rows, select **10**, **25**, **50**,
   or **100** in the page size selector next to the pager. The pager displays the currently visible rows and the total
   number of groups.

2. To invite a new group, proceed as described in [Inviting a Group](#inviting-a-group).
3. To edit a group, proceed as described in [Editing a Group](#editing-a-group).
4. To delete a group, proceed as described in [Deleting a Group](#deleting-a-group).

##### Inviting a Group

Inviting a group registers an external directory group in OpenL Studio and assigns it a role on one or more resources.

To invite a group, proceed as follows:

1. Click the **Invite Group** button.

   The **Invite Group** dialog appears.

   ![](../../images/invite-group-dialog.png "Invite Group dialog")

   *Invite Group dialog*

2. In the **Name** field, type the group name. As you type, a list of matching groups from the connected directory
   service is displayed. Select an existing group from the list.

3. Optionally, provide a description in the **Description** field.

4. To designate this group as OpenL Studio Administrators, select the **Admin** check box.

   When this option is selected, the access management fields are disabled because administrator groups have system-wide
   access and do not require resource-level role assignments.

5. In the **Access Rights** section, configure the group's access to repositories and projects:

   | Field        | Description                                                                                                                                |
   |--------------|--------------------------------------------------------------------------------------------------------------------------------------------|
   | **Resource** | The repository or project to which access is granted. Select from the available repositories and projects listed in the system. |
   | **Role**     | The role to assign for the selected resource: **Viewer**, **Contributor**, or **Manager**.                                      |

   ![](../../images/invite-group-access-management.png "Access Management section of the Invite Group dialog")

   *Access Management section of the Invite Group dialog*

   To grant access to multiple resources, add a new row for each resource. The same resource cannot be assigned more
   than one role.

6. Click **Save** to complete.

##### Editing a Group

To modify a group, proceed as follows:

1. In the group list, locate the group to be changed and click the **Edit** icon.
2. In the edit form, change the group name, description, administrator designation, or resource access assignments as
   needed.
3. Click **Save** to complete.

##### Deleting a Group

To delete a group, proceed as follows:

1. In the group list, locate the group to be deleted and click the **Delete** icon.
2. Click **OK** in the confirmation dialog.
