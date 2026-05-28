# reu-refactoring

# Program Specification

## Input
Snippet of Java code with testcases, time to run semantic checking

## Output
Refactored snippet of Java code which is semantically equivalent to the input snippet and is more comprehensible than the input snippet.

## Description: 

1. Input
	a. code snippet
	b. (user generated?) tests
	c. time to run semantic checking from user <!-- (this step may later change to picking a method to refactor) -->
    - Alternative idea: for semantic verification, user picks one of 3 options (1. fuzzing, 2. verifier, 3. fuzzing+verifier) option 1 needs no further input, options 2 and 3 require a timeout input (default 1 hour or something similar) which will determine how long to run the verifier/fuzzer+verifier before exiting
2. LLM refactoring: prompt an LLM (Claude?) to propose several refactorings
3. Use our relative comprehensibility models to pick several refactorings
4. Semantic verification (most likely in parallel) for amount of time specified by user on our refactorings in order
	a. Run differential testing on the original snippet and refactored snipper (with provided tests as input)
	b. Run formal verifier
		- Create AST using tree-sitter for both original and refactored snippet
		- Translate AST for both snippets into Dafny
		- Find loop invariants using Daikon
		- Run verifier until either sat/unsat or time runs out
    c. If at any point either the fuzzer or the formal verifier fails, pick a new refactoring
    d. If program verifier doesn't return an answer within the specified time limit, return probabilistic measurement based on fuzzer's results
5. If the resulting refactoring is semantically equivalent and more comprehensible according to our metrics, return refactored method
