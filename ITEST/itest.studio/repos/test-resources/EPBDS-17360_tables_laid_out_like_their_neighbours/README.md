# EPBDS-17360 — tables written by OpenL Studio follow the layout of their sheet

Tables created or grown through the REST API, as the MCP server does, broke the layout of the sheet:

- a new table started in column `B`, left of the tables of the sheet;
- it went below the last row Excel kept, a row holding nothing included, so a sheet formatted down to row 1000 put
  it under row 1000;
- a table growing into the table below it moved to the end of the sheet.

Now a new table goes under the lowest table of the sheet, in its left column, after an empty row. A table growing
stays in its place: it takes the empty rows under it while one is left above the next table, and then the rows under
it move down.

`EPBDS-17360.zip` is a project written for this. Its sheet `Policies` holds the Datatype `Policy` at `C3:D5` and the
Data tables `west` at `C8:D12` and `east` at `C15:D18`, two empty rows apart. Row 1000 holds nothing, but has a
height and a filled cell, as Excel keeps a row it formatted. No other suite brings a sheet to that state: their
tables stand in column `B`, and the ones that grow a table, such as `task_EPBDS-16086`, keep a table beside it on
purpose, so that it moves.

`010-setup` creates the project, opens it, lists its tables — every one compiling — and finds the id of `west`.

`020-create-under-the-lowest-table`

- `010-create-south` — the new table `south` stands at `C20:D23`: under `east`, in its column, after an empty row,
  far above row 1000.

`030-grow-in-place`

- `010-append-two-rows` — two rows appended to `west`, which has two empty rows under it.
- `020-every-table-keeps-its-place` — `west` grows in place to `C8:D14`: its first new row takes an empty row, and
  for the second one `east` and `south` move a row down, to `C16:D19` and `C21:D24`, an empty row still above
  `east`.

`040-create-after-the-growth`

- `010-create-north` — the next new table `north` stands at `C26:D29`, an empty row under `south`.
- `020-every-table-compiles` — every table at its place, and nothing fails to compile.

`999-tierdown` closes the project without its changes and deletes it.
