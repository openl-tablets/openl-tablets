# Decision Table Condition Indexing

How a decision table finds the rules to fire without checking every row. Each indexable condition column is turned
into a lookup structure at compile time, and at run time the columns are applied one after another, each one
narrowing the set of rules left by the previous one.

## The chain of indexes

`DecisionTableAlgorithmBuilder` picks one evaluator per condition, then `DecisionTableOptimizedAlgorithm` orders
the conditions and builds the chain:

```mermaid
flowchart LR
    I[Input arguments] --> C1[Condition 1 index]
    C1 -->|rules left| C2[Condition 2 index]
    C2 -->|rules left| S[Remaining conditions as selectors]
    S --> A[Actions of the first matching rule]
```

- Indexed conditions come first, ordered by evaluator priority; conditions that cannot be indexed become selectors
  over whatever rules are left.
- A rule with an empty condition cell matches anything, so it stays in the result of every lookup.
- The order of the rules is preserved, so the table still fires the first matching rule.

## Index kinds

- **Equals** — one column value per rule, looked up by the value the table input evaluates to.
- **Contains in a column array** — the column keeps an array of values, and a single input value is looked up in it.
- **Contains in an input array** — the column keeps a single value and the input is an array; every element of the
  array is looked up and the matching rules are merged.
- **Range** — the column defines a boundary, and the matching rules are found by a binary search.

Every kind exists in two representations. The older one keeps a separate subtree of rules per value; the newer one
keeps flat arrays of rule numbers and merges them with the rules left by the previous condition. The newer
representation is what keeps the memory of large tables flat, so a new index kind should always use it.

The two representations cannot be mixed in any order: an older index does not receive the result of the previous
condition, it is built for one node of it instead. Evaluator priorities keep the older kinds first, so the ordering
falls out of `IConditionEvaluator` priority constants rather than being enforced separately.

## Indexed condition expressions

A condition is indexed when its expression is one of the shapes below, where `input` is a decision table argument
(or a path starting from one) and `column` is the condition column parameter.

| Expression | Column parameter | Index |
|---|---|---|
| `input` | a single value | Equals |
| `input` | an array | Contains in a column array |
| `input` | two boundaries | Range |
| `input == column` | a single value | Equals |
| `contains(column, input)` | an array | Contains in a column array |
| `isEmpty(column) or contains(column, input)` | an array | Contains in a column array |
| `contains(input, column)` | a single value | Contains in an input array |
| `input >= column`, `input < column`, … | a single value or two boundaries | Range |

`contains(input, column)` is indexed only when the input is an array of single values: an array column or a range
column keeps the default evaluator, because those are served by the other index kinds.

`isEmpty(column) or contains(column, input)` is the lookup alone: the check holds for an empty cell, which matches
anything in any case, and the array of a filled cell always holds a value. The check has to name the very column
the lookup searches, and `isEmpty` has to be the built-in function rather than one the project declares.

A column of an alias type, or of arrays of one, asked about a value of another type is compared in the Java type the
alias stands for, the way the expression of the condition compares the two (`ConditionHelper.comparedType`). The
value is never converted to the alias, so its domain is not checked: a value outside it equals no value of the
column, and only a range that holds it or a rule with an empty condition cell matches it. The answer is the same
whether the condition is indexed or evaluated rule by rule, and the expression the engine writes for a column that
holds formulas compares the same way.

Several lookups over the same array may be joined by `or`:

```
contains(codes, code) or contains(codes, linkedCode)
```

Every value is registered in one index, so a rule is found by any of its values. The values may be declared by
other condition columns of the same table, as long as those columns hold values rather than formulas and their
type is the same.

## Conditions that start with a static check

A condition may guard the indexed part with a check on the table inputs only:

```
isEmpty(codes) or contains(codes, code)
isNotEmpty(codes) and contains(codes, code)
isNotEmpty(code) ? contains(codes, code) : fallback
isEmpty(code) ? fallback : contains(codes, code)
```

Such an expression is split in two. The check is compiled as a static method that runs once per table call, and the
lookup is compiled as the indexed expression. The static answer then decides what the index does:

- **or** — a static `true` returns every rule of the index without a lookup, anything else runs the lookup;
- **and** — a static `true` runs the lookup, anything else leaves only the rules with an empty condition cell;
- **? :** — the test points at one of the two parts. When it points at the lookup, the lookup runs; when it points
  at the other part, that part answers the whole condition: every rule of the index when it is `true`, and only
  the rules with an empty condition cell otherwise. Either part may hold the lookup.

The split is applied only when the check uses the table inputs alone and the looked up part is one of the indexed
shapes. In the ternary the part that is not looked up is a second static check, so it has to read the table inputs
alone as well. A
check that reads the condition column answers differently from rule to rule, so such a condition keeps the default
evaluator.

## Conditions written as a call

A condition may hide the shapes above behind a call of another table:

```
matchesDimension(codes, code, fallback)
```

When the called table is written of a single expression — a method table of one line, or a spreadsheet of one step
— that expression is read in the place of the call, with the arguments written where the parameters stand. The
shapes above are then looked for inside it, so the example is indexed when `matchesDimension` is written as
`isNotEmpty(value) ? isEmpty(values) or contains(values, value) : fallback`.

The expression of the called table may name its parameters and call the built-in functions, and nothing else. A
name of its own module — a constant, a field, another table — is read again in the scope of the decision table,
where it may mean something else, so such a call is left as it is. For the same reason a table that carries
dimension properties is never read this way: which of its versions answers a call is decided at run time. An
argument named twice is written twice and therefore evaluated twice, which costs a little for the expression that
gives the value to look up.

The call itself is never replaced at run time: the rules the index does not answer are still evaluated by calling
the table, so the answer of the condition is the same either way.

## Formulas in the cells of a condition

A formula has no value until the rules run, so an index cannot hold its rule. A condition that compares for equality
(`input == column`) or looks the input up in the array of the column (`contains(column, input)`) is still indexed:
the index is built of the rules written as values. The rules with a formula are kept beside the rules with an empty cell, which every lookup
returns, and only they are then checked by the expression of the condition, one by one. The order of the rules
stays the order of the table, and the answer is the one of the row by row evaluation.

A condition on the two bounds of a range written in two columns (`min <= input and input < max`), or on one bound
(`input >= column`, `input < column`), is indexed the same way: the rules with a formula in a bound pass the index
and are checked by the expression. So is a rule written as values with one of its two bounds blank: the expression
of a condition with formulas takes no value for it. A bound that takes the next value (`input > column`,
`input <= column`) keeps the condition row by row, as the value at the end of its type has no next one.

A condition on decimal numbers (`Double`, `Float`, `BigDecimal`) with a formula in a cell is not indexed: the
expression takes such numbers for equal within a tolerance, and an index of them would find other rules.

The values of such a condition are kept after the index is built, and its column gives no domain to the
validation of gaps and overlaps.

## Falling back

Indexing is skipped, and the condition is evaluated row by row, when:

- the expression is not one of the shapes above;
- the condition cells contain formulas, and the condition is not a comparison for equality, a lookup in the
  array of the column or a comparison with bounds that take no next value, or its values are decimal numbers: a
  condition on a column of ranges, or a lookup in an input array, with a formula in a cell is evaluated row by row;
- the condition uses `$Rule` or `$RuleId`;
- the condition uses the parameters of another column in any shape but the chain of lookups above;
- the called table is written of several lines, carries dimension properties, or its expression names anything but
  its own parameters and the built-in functions;
- the column and the input types cannot be converted to each other.

The fallback is always available, so an unrecognized expression costs performance, never correctness.

## Where the code lives

- `org.openl.rules.dt.algorithm.DecisionTableAlgorithmBuilder` — prepares conditions and picks the evaluators
- `org.openl.rules.dt.algorithm.DecisionTableOptimizedAlgorithm` — orders the conditions, builds and walks the chain
- `org.openl.rules.dt.algorithm.DependentParametersOptimizedAlgorithm` — recognizes the expressions that mention the
  column parameters, such as `input == column` and `contains(input, column)`
- `org.openl.rules.dt.algorithm.evaluator` — one evaluator per index kind, plus the selectors used without an index
- `org.openl.rules.dt.index` — the index structures themselves
