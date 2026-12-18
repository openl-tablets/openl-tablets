import i18next from 'i18next'

i18next.addResourceBundle('en', 'system', {
    core: 'Core',
    dispatching_validation: 'Dispatching Validation',
    verify_on_edit: 'Verify on Edit',
    testing: 'Testing',
    thread_number_for_tests: 'Thread Number for Tests',
    thread_number_invalid: 'Number of threads must be positive integer',
    reset_settings: 'Reset Settings',
    restore_defaults_warning: '<0>WARNING!</0> If you click this button, the System settings and the database settings will be restored to their default values. The repository, security and other settings stay as they are. Use this button only if you understand the consequences.',
    restore_defaults_and_restart: 'Restore Defaults and Restart',
    projects: 'Projects',
    maximum_count_of_changes: 'The maximum count of saved changes for each project per user',
    detect_projects_by_excel_files: 'Detect projects by Excel files',
    detect_projects_by_excel_files_info: 'Treat folders without rules.xml as projects when they contain an Excel file in their root. A repository that keeps projects as archives, such as a database or AWS S3 repository, has no folders and lists its projects either way. Enabling this setting slows down the Repository tab.',
    ignored_paths: 'Ignored Paths',
    ignored_paths_info: 'Paths no repository shows or changes, such as the files of a version control system, '
        + 'the output of a build or the temporary files of an operating system: Ant-style patterns relative to '
        + 'the repository root, separated by commas, such as **/.DS_Store. A save of a project keeps the ignored '
        + 'files, and an uploaded project leaves them out. The .git folder is always ignored. To keep the default '
        + 'paths and add your own, write ${repository.default-ignored-paths}, **/build/**.',
    clear_all_history: 'Clear All History',
    other: 'Other',
    audit_log: 'Audit Log',
    audit_retention: 'Keep events for',
    audit_retention_forever: 'Forever',
    audit_retention_info: 'A period with its unit, such as 90d, 2w, 6m or 1y. The events older than it are removed '
        + 'a few minutes after the settings are applied, and then once a day. Leave it empty to keep the events '
        + 'forever.',
    audit_retention_invalid: 'Write a period longer than zero, such as 90d, 2w, 6m or 1y, or leave it empty',
    audit_outputs_console: 'Copy events to the server log',
    audit_outputs_console_info: 'Writes every event to the server log as well, by the OpenL.audit logger, for a '
        + 'log collector to pick up.',
    experimental: 'Experimental',
    experimental_info: 'Features that are not finished yet. Each is off by default, and may change or go away in a '
        + 'later release.',
    markdown_tables: 'Create tables in Markdown files',
    markdown_tables_info: 'Lets Create Table and Copy, and the MCP server, write a table into a Markdown file, a table '
        + 'to a file. Markdown modules are an internal format of OpenL Tablets for its own tests: while this is off, '
        + 'they create tables in Excel modules only. The tables a project already keeps in Markdown files are read '
        + 'and edited either way.',
    database_configuration: 'Database Configuration',
    database_configuration_info: 'Set up a database to be used for managing users in OpenL Studio. Please contact your System Administrator for this information if necessary.',
    update_table_properties: 'Update table properties (\'createdOn\', \'modifiedBy\' etc.) on editing',
    format_tables_on_save: 'Format tables on save',
    format_tables_on_save_info: 'Formats a table with the OpenL table style every time it is saved, created or '
        + 'copied, with no compile. An Excel file uploaded into a project is formatted too. While it is on, the table '
        + 'editor offers no formatting buttons, only the indent of TBasic and ColumnMatch tables.',
    db_url: 'Database URL',
    login: 'Login',
    password: 'Password',
    maximum_pool_size: 'Maximum Pool Size',
    confirm_delete_all_history: 'Are you sure you want to delete all history?',
    confirm_delete_all_history_message: 'Do you really want to clear all local changes between revisions for all users and all projects?',
    delete_all_history_success: 'All history was deleted successfully',
    confirm_apply_settings: 'Are you sure you want to apply the settings?',
    confirm_apply_settings_message: 'All users working with OpenL Studio now will lose all unsaved changes. Are you sure you want to apply these settings now?',
    confirm_restore_defaults: 'Are you sure you want to restore defaults?',
    confirm_restore_defaults_message: 'All users working with OpenL Studio now will lose all unsaved changes. Are you sure you want to restore defaults now?',
})
