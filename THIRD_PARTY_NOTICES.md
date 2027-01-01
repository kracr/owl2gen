# Third-party software in OWL2Gen

The `owl2gen.jar` file and the Docker image contain software written by others, under its own licences.

| Component | Licence | Notes |
|---|---|---|
| Openllet 2.6.5, modified | AGPL 3.0 | Modified for OWL2Gen on 2027-01-01. The source and licence are in `backend/openllet/` in the repository, and in `META-INF/openllet/` in the jar. |
| HermiT 1.4.4 | LGPL 3.0 | Unmodified |
| OWL API 5.5.0 | LGPL 3.0 or Apache 2.0 | Unmodified |

The build also writes two complete lists into the jar:

- `META-INF/THIRD-PARTY.txt`: every Java library with its licence
- `static/third-party-licenses.txt`: the licence texts of the web interface's libraries, also served at
  `/third-party-licenses.txt`
