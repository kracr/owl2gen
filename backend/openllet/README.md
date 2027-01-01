# Patched Openllet

OWL2Gen uses a corrected build of the [Openllet](https://github.com/Galigator/openllet) reasoner, version
`2.6.5-owl2gendl-patch2`. It is included here so that nobody has to build it. You only need this folder if you want to
inspect, change or redistribute Openllet.

| File | Contents |
|---|---|
| `maven-repo/` | The compiled modules. `backend/pom.xml` reads them from here. |
| `openllet-2.6.5-owl2gendl-patch2-source.zip` | The complete source of this build, without upstream's test data. |
| `joincondition-npe.patch` | The code change on its own, against the upstream tag `2.6.5`. |
| `LICENSE-AGPL-3.0.txt`, `LICENSE-openllet.txt` | Openllet's licence. |

Openllet is licensed under the GNU Affero General Public License, version 3. Modified for OWL2Gen on 2027-01-01: one
comparison in `JoinCondition.java`, and the version number in the `pom.xml` files.

## Rebuilding it

Unzip the source and run this inside its folder:

```
mvn deploy -pl module-owlapi -am "-Dmaven.test.skip=true" "-Denforcer.skip" "-DaltDeploymentRepository=local::default::file:///absolute/path/to/OWL2Gen/backend/openllet/maven-repo"
```

If you change the code, also change the version number, both here and in `backend/pom.xml`. Otherwise Maven keeps
using the copy it has already stored in `~/.m2`.
