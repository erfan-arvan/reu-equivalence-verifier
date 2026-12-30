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

P and Q are proved equivalent if their source texts are identical character for character, or if
neither text contains a backslash followed by `u` and the texts are identical after replacing
`\r\n` and `\r` with `\n`.

The second rule needs the restriction. The compiler translates Unicode escapes before it splits
the input into lines (JLS 3.3, then 3.4), so an escape for a carriage return combines with the raw
character after it. `\u000d` followed by a raw `\r` is two line terminators, while `\u000d`
followed by a raw `\n` is one (CR LF). Inside a text block this changes the string's value, but
replacing raw terminators would make the two texts equal. The corpus case
`src/test/resources/regression/unicode-cr-escape-before-line-terminator` shows this with a witness
(`UnicodeEscapeRegressionTest`).

Without a backslash followed by `u`, the text has no Unicode escapes, so every line terminator in
the translated input is a raw one. JLS 3.4 treats the three raw terminators identically. They
cannot occur inside string or character literals, and text blocks normalize them to `\n`
(JLS 3.10.6). So identical normalized text means identical programs. Checking for any `\u`,
rather than for real escapes of a carriage return, rejects more than necessary but needs no lexer.

Empty and whitespace-only inputs are rejected by the runner before Stage 0 runs (`INPUT_ERROR`).
They are not unsound to accept, but a blank file in the pipeline means an earlier step failed.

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
- The wrapper has no supertype, so "method must override a supertype method" is also accepted, only
  for a method declared directly in the wrapper (an `@Override` on a snippet's method). The
  annotation has no run-time effect and stays in the model, where annotations are compared like
  any other part of the program. In a full file, or in a type nested in a snippet, the error is
  still rejected.

## Stage 1: Inline Temp

The stage normalizes each program on its own by inlining temporaries, then compares the results
with the same comparator and second opinion as alpha-renaming. If N(P) = N(Q), then
P ≡ N(P) = N(Q) ≡ Q. Normalizing both programs covers both directions: a temporary in P proves
Inline Temp, one in Q proves Extract Variable. The stage claims a proof only if it inlined at least
one temporary. Each step rewrites `T x = e; U[x];` to `U[e];` and is taken only under the
conditions below (`InlineTemp`).

**Proved model.** Each step is an instance of `M-main`, case `W2`, of the KeY/REFINITY Inline Temp
package (`key-refinity-reproduction/2-inline-temp/inline-temp-v2-U-context`), with `S` empty:
`x = e; Mid; h = x; Upost;` becomes `Mid; h = e; Upost;`. KeY closed `M-main` and `W2`. How each
condition of the model is established:

| Model condition | How the stage establishes it |
|---|---|
| Nothing runs between the definition and the use except `Mid` | The use is in the statement right after the declaration, in the same block; neither statement is labelled. |
| `Mid` completes normally and writes no location (case `W2`, so `e` may throw) | `Mid` is the code evaluated before the hole in that statement. It may contain only literals, `this`, type names, and reads of locals and parameters (with `-`, `+`, `~`, `!`). Where a read's value is used as an operand or argument it must be of primitive type, so no unboxing can throw. None of these can throw, write or call. |
| `e` writes nothing that `Mid` reads; `Mid` writes nothing (so nothing `e` reads, and no common location) | `Mid` reads no fields or array elements. Its local reads must not be of a variable that `e` assigns or increments; an assignment in `e` whose target cannot be resolved stops the step. Lambdas and local or anonymous classes are excluded, so calls in `e` cannot assign locals. |
| The hole is evaluated exactly once, after `Mid`, and `Upost` is the rest | The path from the hole to its statement passes only through positions Java evaluates unconditionally, left to right (JLS 15.7): operands of binary operators other than the right of `&&` and `\|\|`; unary operands; the condition of `?:`; a call's target and arguments; an array index; the right-hand side of an assignment (whose left-hand side evaluates only `Mid` code; for `op=`, only a primitive local); a `return`, local initializer or `if` condition. Loops, `?:` branches, `switch`, `assert`, and instance and array creation are excluded; `new C(...)` initializes `C` before its arguments (corpus case `inline-temp-class-initialization-order`). |
| `x` is not read or written by `e`, `Mid` or `Upost`, and is dead afterwards | `x` has exactly one reference in its block, a read, and it is the hole. A same-named reference that cannot be resolved stops the step. |
| `h` is fresh | `h` is the hole's value, not a source variable. |

**Types.** The model declares `x`, `h` and `e` as `int`, but it never computes with the value:
it evaluates `e`, stores the value in `x` and copies it to `h`. The proof therefore uses no
property of `int` and holds for every type whose values are stored and copied unchanged. The
step is used for any type, primitive or reference, under the three conditions of
`Substitution.preservesTyping`, which any rule that replaces a variable by an expression can use:

- *No conversion is added or removed.* `x` is declared with an explicit type (not `var`) and `e`
  certainly has exactly that type, so assignment conversion in `T x = e;` is the identity (no
  widening, narrowing, boxing or unboxing). Spoon's own type is not used for this, because in
  noclasspath mode it is guessed from the context (`int t = unknown();` reports `int`, though the
  method may return `Integer`). `CertainTypes.exact` answers for primitives as before (primitive
  literals, explicitly typed primitive locals and parameters, primitive fields and fixed-arity,
  non-generic methods declared in the class that contains the access, called through `this` with
  parameter types exactly the certain argument types, and operators over these), and for
  reference types only where the expression fixes its type by itself: string literals, reads of
  explicitly typed locals and parameters of the same method, `new C<A>(...)` with explicit type
  arguments and no class body, and array creations. Calls and field reads of reference type, the
  `null` literal, diamond creations (inferred from the target), reference conditionals (poly
  expressions), casts and types with wildcards are not answered, so the step is not taken.
- *The use sees the same static type.* Overload resolution, field and static member selection,
  numeric promotion, boxing, string conversion and type inference at the use depend only on the
  static type of the hole, which is the same. Type names are compared as written in the same
  method, where a name always denotes the same type, because local classes are excluded
  (corpus case `inline-temp-reference-widening-changes-overload`: `Object o = s;` is not inlined).
- *`float` and `double` are excluded.* Before Java 17, an expression that is not FP-strict may
  keep an intermediate result with an extended exponent, which storing it in a variable rounds
  (value set conversion), so the inlined expression could produce a different result.
- Overflow is irrelevant, since the step introduces no arithmetic.
- *Constant folding is unchanged.* Either `x` is `final` (then `x` is a constant variable exactly
  when `e` is a constant expression), or `e` contains something that is never constant: a call,
  an assignment, an increment, an array access, a creation, or a read of a non-final variable.
  Otherwise inlining `int t = 1;` into `("a" + t) == "a1"` would make it a compile-time constant
  and change the result (corpus case `inline-temp-string-constant-folding`).

**Other conditions outside the model.**

- *Names keep their meaning.* `e` moves into the next statement of the same block, where every
  name means the same unless the statement declares it. If the statement is a local declaration,
  `e` must not mention its name.
- *External calls are unchanged.* The model compares results, exceptions and final state. Our
  observation model also observes external calls: `Mid` makes no calls and `e` runs exactly once
  in both programs, so the sequence of calls is the same.

The step is not used for `float` and `double`, for temporaries whose type or initializer type is
not certain, for conditional uses (the conditional-hole models are open), or for temporaries whose
single use is not in the next statement (the `S` part of the model, which needs effect analysis
of arbitrary statements). The type generalization is an argument about the model, not a new KeY
run: re-running `M-main` and `W2` with `x`, `h` and `e` of another type would machine-check it.

## Stage 1: Slide Statements

The stage puts the statements of every block of each program into one canonical order, then
compares the results like the other Stage 1 rules (`NormalFormCheck`). It claims a proof only if
the order of at least one block changed. A statement moves only past statements it is independent
of (`SlideStatements`); the order is the topological order of the dependence graph that always
takes the available statement with the smallest sort key: its printed form (comments removed)
with parameters named by position and other locals by order of first occurrence in the
statement, then the printed form with the real names to break ties. So the order does not depend
on the names of locals, and programs equal up to renaming are sorted alike, unless two statements
differ only in their names. The key only chooses among valid orders. Every
topological order of that graph is reachable from the original order by swapping adjacent
independent statements, so the rewrite is a sequence of single swaps. Two orders that differ by
such swaps have the same graph and get the same canonical order.

**Proved model.** Each swap `A; B` to `B; A` is an instance of the KeY/REFINITY model
`SlideStatements/Correct` (closed automatically, `slideStatements.aer`). How each condition of
the model is established:

| Model condition | How the stage establishes it |
|---|---|
| A writes nothing B reads or writes, and B writes nothing A reads | Case 1: both statements are *local* (`LocalEffects`): declarations, assignments, compound assignments and increments over literals and locals or parameters of explicitly declared primitive type, with no field, array, call, creation or cast. Their read and write sets are exact sets of names, and they must not overlap (a declaration counts as a write of its name). Case 2: one is a local declaration whose initializer writes nothing; the other statement is arbitrary but does not mention the declared name and assigns, increments or declares none of the names the initializer reads. A local is written only through its name, since lambdas and local classes are excluded. |
| At most one of A and B completes abruptly | Local code cannot throw: it has no `/`, `%`, `instanceof`, cast, unboxing, null check, array access or call, and it contains no jump. |
| If one completes abruptly, the other writes nothing observed afterwards | Case 1: neither completes abruptly. Case 2: the only write is the declared variable, which is in scope only in the rest of the block; no `catch` or `finally` block can read it (corpus case `slide-statements-assignment-past-throwing-store` shows why an assignment to an existing local is not allowed). |

**Conditions outside the model.**

- *Names keep their meaning.* Variables are compared by name. Inside one method body, outside
  lambdas and local classes, a local cannot shadow another local or a parameter, so a name in two
  statements of one block means one variable. A declaration does not move past a statement that
  mentions its name, which would let it capture a field (corpus case
  `slide-statements-declaration-captures-field`).
- *Arithmetic.* Local code is evaluated with the same operand values in both orders, so Java's
  wrap-around arithmetic gives the same results; the model's mathematical integers do not matter.
- *External calls are unchanged.* A statement that moves past another is local and calls
  nothing, so the sequence of calls is the same.

Jumps (`return`, `throw`, `break`, `continue`, `yield`) and explicit constructor calls never
move, and nothing moves past them.

The rule does not move statements that touch fields, arrays or the heap past each other, or
assignments to existing locals past arbitrary statements; those need effect analysis beyond what
is syntactically certain.

## Stage 1: Consolidate Conditional Expression

The stage merges conditions that guard the same statement, in each program, until no rewrite
applies (each time at the first place in source order), then compares the results like the other
Stage 1 rules (`NormalFormCheck`). It claims a proof only if it merged at least one condition.
`a && b && c` parses as `(a && b) && c`, and merging outermost first produces the same shape, so
chains in either program meet (`ConsolidateConditional`).

**Proved models.** `ConsolidateConditionalExpression/Correct` (both closed automatically):

| Rewrite | Model | How the stage establishes the model's conditions |
|---|---|---|
| `if (a) { if (b) S }` to `if (a && b) S` | `ANDs`: no condition; `a`, `b` and `S` are arbitrary | Neither `if` has an `else` or a label, and the inner `if` is the only statement of the outer then-branch. |
| `if (a) S; if (b) S;` to `if (a \|\| b) S` | `ORs`: `S` always completes by a return or an exception | The two `if` statements are adjacent in one block, have no `else` or label, and their bodies are structurally equal. `S` is a `return` or `throw`, or a block whose last statement is one, with no `break`, `continue` or `yield` inside. Such a block cannot complete normally (JLS 14.22) or by any other jump. |
| `if (a) S else if (b) S` to `if (a \|\| b) S` | `ORs`, after one JLS step | The same conditions on `S`; the inner `if` has no `else`. Because `S` always returns or throws, `if (a) S else T` behaves like `if (a) S; T` (JLS 14.9.2), which is the sequential case. |

**Conditions outside the model.**

- *Evaluation order.* `&&` and `||` evaluate their right operand only when needed, left to right
  (JLS 15.23, 15.24), which is the order of the original tests. The non-short-circuit `|` and `&`
  are never produced (corpus case `consolidate-conditional-non-short-circuit`), and the operands
  keep their order (`consolidate-conditional-swapped-conditions`).
- *Types.* Conditions are `boolean` or `Boolean` in both programs and unboxed at the same point.
- *Labels.* A labelled `if` is not merged, since a `break` to its label would change meaning.

The rule does not merge bodies that can complete normally or by `break` or `continue` (the model
covers only returns and exceptions; corpus case `consolidate-conditional-body-completes-normally`
shows the normal case is wrong), or `if` statements with another `else`
(`consolidate-conditional-outer-else`).

## Stage 1: Consolidate Duplicate Conditional Fragments

The stage moves statements that both branches of an `if` share out of it, in each program, until
no rewrite applies (each time at the first place in source order), then compares the results like
the other Stage 1 rules (`NormalFormCheck`). It claims a proof only if it moved at least one
statement (`ConsolidateFragments`). In both rewrites the two copies of the moved statement `P` must
be structurally equal, `P` must not be a local declaration (its scope would change), and the `if`
must have an `else` and no label.

**Postfix.** `if (e) { Q1; P } else { Q2; P }` becomes `if (e) { Q1 } else { Q2 } P`. This is the
model `ConsolidateDuplicateConditionalFragments/ExtractPostfix` (closed automatically), which has
no side condition.

| Concern | How the stage handles it |
|---|---|
| `Q1` or `Q2` completes abruptly | Then `P` is not reached in either program (JLS 14.2, 14.9). This is a direct argument, so it does not depend on what the model's abstract statements may do. A `break` that targets the `if` itself would reach `P` only after the move, so labelled `if` statements are excluded (corpus case `consolidate-fragments-labelled-break`). |
| Names in `P` | `P` must not mention a name declared in either branch. After the move it would bind to a field or another variable (corpus case `consolidate-fragments-postfix-declaration-captures-field` shows the related declaration case). |

**Prefix.** `if (e) { P; Q1 } else { P; Q2 }` becomes `P; if (e) { Q1 } else { Q2 }`. The model
`ExtractPrefixCorrect` (closed automatically) requires that `e` and `P` write nothing the other reads
or writes, that at most one of them completes abruptly, and that `P` writes nothing observed
afterwards. The stage uses a stronger condition on `e` in place of the last one, and argues
directly:

| Condition | How the stage establishes it |
|---|---|
| `e` has no effect and cannot throw | `e` is local and writes nothing (`LocalEffects`): literals, primitive locals and parameters, and operators other than `/`, `%` and `instanceof`, with no call, field, array, cast or assignment. |
| `P` does not change `e` | `P` assigns, increments and declares none of the names `e` reads. Locals are written only through their names, since lambdas and local classes are excluded. |
| Result | `e` has the same value before and after `P`, and evaluating it can neither be seen nor fail, so moving it past `P` is unobservable. Whether `P` completes normally or abruptly, both programs then do the same. |

Corpus cases `consolidate-fragments-prefix-past-effectful-condition` and
`consolidate-fragments-prefix-writes-condition-variable` show why both conditions are needed.

**External calls.** Each path through the `if` runs `P` once before and after the move, in the
same position relative to the other calls, so the sequence of external calls is unchanged.

The rule does not move fragments out of an `if` without `else` (corpus case
`consolidate-fragments-no-else`), out of `switch` statements or `try` blocks, or past conditions
that call methods or read fields.

## Stage 1: combined

The stage looks for steps of the Stage 1 rules that turn P and Q into the same program, up to
alpha-renaming (`CombinedSearch`). Each step applies one rule at one place in one program. If P
becomes R by steps p1..pm and Q becomes R by steps q1..qn, every step preserves behavior, and
equal programs behave alike, then P ≡ R ≡ Q. Soundness therefore needs exactly the same three
things as the single-rule stages:

1. *Every step preserves behavior on the program it is applied to.* Each rule's steps are the
   rewrites of its single-rule stage, with the same checks (sections above). The search calls a
   rule only on the current program: a program is never copied, but rebuilt by parsing its source
   again and replaying its steps, so every check, including name resolution, runs on a freshly
   built model of the current program, never on facts remembered from an earlier version. Each
   rule's own checks keep every reference bound to the same declaration across its step (Inline
   Temp: no capture by the next statement's declaration; Slide Statements: a declaration never
   moves past a statement that mentions its name; Consolidate Duplicate Conditional Fragments: the
   moved statement declares nothing and mentions no name declared in a branch; Consolidate
   Conditional Expression moves no statement across a declaration). Corpus case
   `combined-declaration-captures-field` checks that a chain does not get around this.
2. *The comparison does not equate different programs.* The end programs are alpha-renamed and
   compared with the same comparator and second opinion as the other Stage 1 rules.
3. *The certificate is what was checked.* Before reporting a proof, the stage replays the
   certificate from the two source texts (`Certificate.check`): each step is looked up again in the
   list of steps its rule offers on the rebuilt program, which re-runs all of the rule's checks,
   and must have the recorded description. Replay confirms the recorded sequence; it uses the
   same rule implementations, so it does not show that they are correct (see trusted
   assumptions).

The search strategy affects only which pairs are proved, never soundness. No unique normal form is
claimed: the rules are not shown to be confluent, so two equivalent programs may normalize
differently, which is why the search also starts from the original programs, and normalization is
run under several rule orders (rotations of the registry order). Every program a side passes,
during normalization or the search, is recorded in a table for that side, keyed by its printed form
after alpha-renaming, and a key present on both sides is a meeting. This only proposes candidates:
a key is a string, and two different programs could in principle print alike, so every meeting is
accepted only after its certificate passes the replay and comparison of item 3, exactly like a
goal found within one search state. The tables, intermediate programs and rule orders add
candidates; they never weaken that check. Normalization stops
at a repeated program or a step limit, and the search at the goal, an empty queue, a depth or
state limit, or the shared deadline; reaching a limit gives `INCONCLUSIVE`. A pair that needs no
step is left to the earlier stages.

## Trusted base

- The JDT compiler embedded in Spoon (parsing and name resolution).
- The Stage 1 rule implementations faithfully implement the transformations whose models KeY
  closed, and check every condition the sections above list. This is assumed, not proved: the
  proofs are about the abstract models, and the tests and witnessed corpus cases only sample the
  implementations.
- Spoon's model construction.
- The JVM and the Java standard library.
