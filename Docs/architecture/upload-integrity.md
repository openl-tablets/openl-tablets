# Upload Integrity

How OpenL Studio tells a whole uploaded file from a part of one, so a rule module that did not arrive in full
never reaches a project.

## Why a signature is not enough

An upload used to be checked by its first four bytes: `50 4B 03 04` for a ZIP-based workbook, `D0 CF 11 E0` for a
legacy one. Those bytes say what the content claims to be, not whether all of it arrived — and a client that
loses part of a payload sends a perfectly valid beginning. The file is stored, the API answers success, and the
module fails much later, when someone opens it
([EPBDS-16379](https://jira.eisgroup.com/browse/EPBDS-16379)).

Apache POI cannot close that gap either. A workbook that lost only its ZIP tail — the central directory and the
end-of-central-directory record, about 3% of the bytes — is opened by `OPCPackage.open(File)`, by
`OPCPackage.open(InputStream)` and by `WorkbookFactory.create(...)`, all reporting every sheet. `ZipPackage`
first tries random access and, when that fails, silently falls back to a stream source that walks local file
headers only, which is exactly the damage worth detecting.

## What is verified

`FileIntegrityValidator` (`org.openl.studio.common.validation`) reads the structure each format records about
itself. It runs **before** the content reaches a repository and before POI is involved at all.

- **`.xlsx`, `.xlsm`, `.zip`** — the archive is opened through its **central directory**, which lives at the end
  of the file, so content that lost its tail is refused instead of being read up to the cut. Every entry is then
  read to its end and matched against the size and the CRC32 the directory records for it. An `.xlsx` or `.xlsm`
  must also carry `[Content_Types].xml`, so a plain archive renamed to a workbook is refused.
- **`.xls`** — the OLE2 document is opened and its workbook stream (`Workbook`, or `Book` for BIFF5) is walked to
  the end through the document's own allocation table.
- **Anything else** — written as it arrives. Its format is unknown here, so there is nothing to verify against.

A file the format libraries refuse to read is reported as damaged, whether they signal it by an `IOException` or
by an unchecked exception of their own.

An archive that is about to be unpacked into a project is checked one step further: every workbook it carries is
verified as a workbook of its own, because an archive records what each entry held when it was packed and stays
intact around a module that was already damaged before it went in. What is left beside a module is not read as
one — the owner file Excel keeps while a module is open (`~$Name.xlsx`), the resource fork macOS packs into
`__MACOSX`, and an entry the archive records as empty. Whether an empty module is of any use is answered by
compiling it, not by this check.

## Where it runs

Every path that accepts uploaded content and writes it to a project or a repository:

| Path | Entry point |
|---|---|
| Files API — create, update, multipart upload | `ProjectFilesServiceImpl` |
| Upload through a transfer link | `ProjectFilesServiceImpl`, which `TransferHandler` forwards the body to |
| Files API — archive expanded into a folder | `FileArchiveSupport.readArchive` |
| Project created from uploaded module files | `DesignTimeRepositoryController.createFromContent` |
| Project created from an uploaded archive | `ZipArchiveValidator` — the archive **and** the workbooks it carries |
| Merge conflict resolved with an uploaded file | `ProjectsMergeConflictsServiceImpl` |

> [!Note]
> A new endpoint that accepts uploaded content is expected to verify it the same way. Reading the directory of an
> archive is the only check that sees the damage; a signature check, POI, and any streaming ZIP reader do not.

## Cost and bounds

The central directory is read in one seek; verifying the entries costs one pass over the uncompressed content.
Every bound the check applies is listed here, because each one narrows what it promises:

- **The validator rejects uploads larger than 1000 MB when it needs a temporary copy.**
  The validator copies the stream to a temporary file for random access.
  It stops at the limit and returns `file.content.too-large.message` to the client.
  The same limit applies when OpenL Studio compares a single file with the working copy, even for plain text.
  If OpenL Studio cannot create, write or open the temporary file, it reports a file operation error.
  Only a failed format check causes OpenL Studio to report damaged content.
- **An archive that unpacks to more than 2 GB keeps the structural check and skips the per-entry checksums.**
  Reading it would turn the verification into a decompression bomb of its own. The archive is still refused when
  it lost its tail — the damage an interrupted upload leaves — but a change inside an entry of such an archive is
  not seen. Its entries are bounded when the archive is unpacked instead, as described below.
- **A workbook of more than 100 MB carried by an archive keeps the checksum the archive records for it** and is
  not opened as a workbook of its own, which would mean holding it in memory. A rule module is orders of
  magnitude smaller.

Three more bounds keep an entry that lies about its size from being read without end:

- **Verifying an archive** stops one byte past the size the directory declares for the entry, and refuses the
  entry when what arrives is longer.
- **Creating or updating a project from an archive** unpacks each entry through
  `FileIntegrityValidator.boundedEntry`, which reads no further than the size the directory declares for the entry
  and fails one byte past it. An archive of more than 2 GB reaches that step with its checksums unchecked, so this
  is what keeps an entry of it that declares a few bytes from unpacking until the disk is full: what it writes is
  bounded by the sizes the archive declares. `ZipProjectSaveStrategy` answers such an entry with
  `file.archive.invalid.message` (`400`), and `ZipFileProjectCreator` with the failure of the project creation
  (`409`), which names the entry. The project is not saved, and the temporary files are removed as for any other
  failure of the upload. An honest archive of any size is unpacked as before.
- **Expanding an archive into a folder** reads each entry into memory, so the caller's own caps apply first —
  100 MB per entry and 200 MB in total — and the checksum is compared once the entry is read. That path also
  refuses an archive that stores its entry names in an encoding of its own: a ZIP name is UTF-8 only when the
  archive says so, and bytes of any other encoding would name the written file after characters nobody can
  address.

The REST layer supplies a stream. For random access, the validator copies the stream to a temporary file.
Only the owner can read this file.

The files API opens the copy with `DELETE_ON_CLOSE`.
The file system deletes the copy when the API closes the stream after the write.
On POSIX systems, the file system unlinks the copy when the API opens it.
Thus, an interrupted request leaves no temporary file.

If a replacement requires no formatting, the files API compares the temporary file with the file in the working copy.
The API rewinds the stream only if the files differ.

The validator deletes the temporary archive after it reads the entries.
It checks entries that are already in memory without making another copy.

## What is out of scope

The check answers "did all of it arrive", not "is this the file the author meant to send". A client that damages
a payload **before** hashing or sending it produces a request that is consistent with itself; only a digest taken
from the original file, carried end to end, would catch that. `Content-Digest` (RFC 9530) support is tracked
separately.
