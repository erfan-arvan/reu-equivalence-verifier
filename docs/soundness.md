# Soundness argument

The verifier may report `EQUIVALENT` only if the original method P and the refactored method Q
return the same outputs and make the same external calls for every admissible input (the
"uninterpreted external calls" observation model). False rejections are acceptable; false
acceptances are not.

## Runner

- A stage result counts only if the stage returns `Proved` before the deadline. Exceptions,
  `null`, timeouts and late proofs are all inconclusive.
- No stage can report non-equivalence; the result type has no such value.

## Stage 0: exact text

P and Q are proved equivalent if their source texts are identical after replacing `\r\n` and `\r`
with `\n`. JLS 3.4 treats the three line terminators identically. They cannot occur inside string
or character literals, and text blocks normalize them to `\n` (JLS 3.10.6). So identical
normalized text means identical programs.

## Stage 1: alpha-renaming

The stage parses P and Q with Spoon and applies a normalizer N to each, then compares N(P) and
N(Q) structurally. If they are equal, then P ≡ N(P) = N(Q) ≡ Q. Soundness needs three things.

**1. N preserves behavior** (`AlphaRenamer`). N renames each parameter, local variable and catch
variable to `__reu_v<k>`, numbered by declaration order, and every reference along with its
declaration.

- Distinct declarations get distinct names, so no variables are merged.
- The `__reu` prefix is checked to be absent from both inputs, so a new name cannot capture a
  field, method or type.
- Fields, methods and types are never renamed.
- Parameter and local names are not observable under the observation model.

**2. Bindings are correct.** References are bound to declarations by Spoon's lexical lookup. That
lookup is relied on only inside the allow-list (`ConstructGuard`). Lambdas, anonymous and local
classes, records and pattern variables stop the stage until each has its own argument. A
reference that does not resolve to a renamed declaration stops the stage (`UNRESOLVED_BINDING`).
Whether a name is a local or a field comes from the compiler (JDT), and the comparison checks it,
because a field read and a variable read are different node types.

**3. Comparison does not equate different programs** (`StructuralComparator`).

- It visits every property Spoon's metamodel defines for each node.
- It skips only these:
  - source positions, comments and literal spelling (`0x10` vs `16`);
  - properties that are views of another, compared property;
  - derived properties, which are computed from compared properties or from JDK classes. The list
    is checked against the metamodel by `DerivedPropertiesTest`;
  - whether a block was written with braces.
- A value it cannot compare counts as a difference.
- Spoon's own `equals` must also agree, as a second opinion. It is not enough alone: it ignores
  `switch` case kind (see the `switch-fallthrough-only-case-kind-differs` corpus case).

**Parsing** (`SpoonParser`).

- Every compiler error is rejected except "dependency not on the class path" errors. Under those,
  unresolved names are kept as written in both programs and must still match.
- A bare method is wrapped in a synthetic class, and is never compared with a full class.

## Trusted base

- The JDT compiler embedded in Spoon (parsing and name resolution).
- Spoon's model construction.
- The JVM and the Java standard library.
