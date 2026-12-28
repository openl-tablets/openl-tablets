#### Managing Users

In OpenL Studio, access to repositories and projects is controlled through role-based ACL assignments. In environments
without external user management, access is managed directly per user in the **Users** tab. In environments integrated
with an external user management system, access can additionally be managed at the group level through the **Groups**
tab.


The initial administrator account is configured through the `security.administrators` property in the application
configuration. The administrator can then create and manage additional users through the **Administration** panel.

The following topics are included in this section:

- [Viewing a List of Users](#viewing-a-list-of-users)
- [Creating a User](#creating-a-user)
- [Editing a User](#editing-a-user)
- [A User Profile Without an Email or a Display Name](#a-user-profile-without-an-email-or-a-display-name)
- [Deleting a User](#deleting-a-user)
- [Managing Users in Case of Third Party Identity Provider](#managing-users-in-case-of-third-party-identity-provider)

##### Viewing a List of Users

To view a list of users, proceed as follows:

1. In the **Administration** panel, select the **Users** tab.

   The system displays a list of OpenL Studio users.

   ![](../../images/users-list.png "Users list in the Users tab")

   *Users list in the* **Users** *tab*

   The **Last Login** column displays the time of the last successful sign-in for every user. Users who have never
   signed in are marked as **Never**.

   The list is sorted by last login, the most recent sign-in first; users who have never signed in come last. To sort
   the list by another column, click the column header. Clicking the header again reverses the sort order.

   To find a user, start typing a username, full name, or email in the search field of the top bar, named **Users**
   on this page. The list is filtered as you type. The search is case-insensitive and matches any part of these
   values. To reset the filter, clear the search field.

   By default, 10 users are displayed per page. To change the number of displayed rows, select **10**, **25**, **50**,
   or **100** in the page size selector next to the pager. The pager displays the currently visible rows and the total
   number of users.

   In environments integrated with an external user management system, the **Groups** column displays each user's group
   memberships as color-coded tags:

    - **Green** — an external identity provider group that matches a group registered in OpenL Studio. Permissions
      assigned to that group in OpenL Studio are applied to the user.
    - **Red** — an administrator group.
    - **Blue** — the configured Default Group.
    - **Gray** — an external identity provider group that does not match any group registered in OpenL Studio. Unmatched
      groups are shown individually or collapsed into a **+N** badge indicating the count of unmatched groups. Click
      the badge to expand the full list, then click **Show less** to collapse it again without reloading the page.

   ![](../../images/users-list-group-colors.png "Users list showing color-coded group membership")

   *Users list showing color-coded group membership*

2. In the **Users** tab, perform either of the following:

- To create a user, proceed as described in [Creating a User](#creating-a-user).
- To edit a user, proceed as described in [Editing a User](#editing-a-user).
- To delete a user from the system, proceed as described in [Deleting a User](#deleting-a-user).

##### Creating a User

To create a new user, proceed as follows:

1. On the **Users** tab, click **Add User**.

   The system displays the **Add User** form.

   ![](../../images/create-user-form.png "Creating a user")

   *Creating a user*

2. In the **Username** field, specify the user login name.
3. In the **Email** field, enter the user email. This field is required.

4. In the **Password** field, enter a password. This field is required.

   This field is unavailable for external users.

5. Optionally, enter the user’s first and last name.

6. To change the display name pattern, in the appropriate field, select either **First Last** or **Last First**.

   If the **Custom** option is selected, the field becomes editable and any display name can be entered.

   The **Display Name** field is required regardless of the selected pattern.

7. In the **Access Rights** section, configure the user’s access to repositories and projects:

   | Field        | Description                                                                                                           |
   |--------------|-----------------------------------------------------------------------------------------------------------------------|
   | **Resource** | The repository or project to which access is granted. Select from the available repositories and projects. Mandatory. |
   | **Role**     | The role to assign for the selected resource: **Viewer**, **Contributor**, or **Manager**. Mandatory.                 |

   To grant access to multiple resources, add a new row for each resource. The same resource cannot be assigned more
   than one role.

   For a description of available roles and their permissions, see [Understanding Roles](01-groups.md#understanding-roles).

8. Click **Save** to complete.

The system displays the new user in the **Users** list. If the username and password values are the same, an exclamation
mark is displayed next to the username. A user can change the password to improve security.

![](../../images/user-matching-password.png "User list with a password security warning")

*User list with a password security warning*

##### Editing a User

Only an administrator can edit another user's account, group membership, or password on this page. To update your own
information or password, use **My Profile**. Changing your own password there requires the current password.

To edit a user, proceed as follows:

1. In the **Users** list, locate the user to be modified and click the username.
2. In the **Edit User** form, modify user data or access management settings as required.

   The username and the administrator accounts defined in the `security.administrators` property cannot be changed.
   **Email** and **Display Name** cannot be empty.

   For external users synchronized with Active Directory or an SSO provider, only fields not provided by the external
   system are editable.

3. Click **Save** to save the changes.

##### A User Profile Without an Email or a Display Name

OpenL Studio does no work for a user whose email or display name is empty. The rule applies to every user, also to
administrators and viewers. It also applies to every way to work:

- The screens show only the **Complete Your Profile** window until the user enters the values.
- The REST API answers `409 Conflict` to every request, also to a read request, and names the empty fields.
- The tools of the MCP server fail with the same reason and with the address of **My Profile**.

The user can still sign in and out, read and change the own profile, and verify the email. The general information about
OpenL Studio, such as its version, also stays available. After the profile is complete, the user continues with the
same sign-in or token.

A user can have an empty value for one of these reasons:

- The user is an administrator from the `security.administrators` property who did not complete the profile.
- The user comes from an upgrade of OpenL Tablets 5.x.
- The identity provider sends no email or no display name.

An administrator with a complete profile can fill **Email** and **Display Name** in the **Edit User** form. A script
completes its own profile with the `PUT /rest/users/profile` request. This request keeps the values that it does not
contain. When an external system controls the empty field, enter the value in that system.

##### Deleting a User

The **Administrators** group in OpenL Studio must contain at least one administrator. The only remaining administrator
cannot be deleted.

Initial users created during OpenL Studio installation and the currently logged in user cannot be deleted.

To delete a user, proceed as follows:

1. In the **Users** list, locate the user for deletion and click the **Delete** icon.
2. Click **OK** in the confirmation dialog.

##### Managing Users in Case of Third Party Identity Provider

There are some differences in managing users when OpenL Studio is configured to authenticate against a third party
identity provider, such as an SSO provider or Active Directory.

A user is created in OpenL Studio automatically upon the user’s first login using credentials from the identity
provider. Users cannot be added manually. User information such as first name, last name, display name, and email
address is retrieved from the identity provider and saved to OpenL Studio with those fields locked for editing. If some
information is not available from the identity provider, the corresponding fields are editable in OpenL Studio. An
exception applies to SSO with external user management, where user data cannot be edited in
**Administration \> Users** and only partial data can be edited in the user profile section.

On each login, OpenL Studio synchronizes user information with the identity provider and updates any fields that have
changed, as described in
[Synchronizing with a Third Party Service](../../getting-started.md#synchronizing-with-a-third-party-service).

In integrated environments, the **Edit User** form shows read-only account and personal information synchronized from
the identity provider. The form also displays the following:

- **Access Rights**: Administrators can add direct resource-level role assignments on top of the inherited group
  permissions.

Permissions can be managed at the group level by inviting a group with the same name as defined in the identity provider
and assigning it the required roles. Group membership is automatically resolved from the identity provider at login and
does not require manual maintenance in OpenL Studio. Additional resource-level role assignments can also be applied
directly on a user.
