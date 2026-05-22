# reu-refactoring

# Program Specification

## Input
Snippet of Java code with testcases, time to run semantic checking

## Output
Refactored snippet of Java code which is semantically equivalent to the input snippet and is more comprehensible than the input snippet.

## Description: 

1. take input method, tests, and time to run from user (this step may later change to picking a method to refactor)
    - Alternatively Nadeeshan's idea: user needs to picks one of 3 options (1. fuzzing, 2. verifier, 3. fuzzing+verifier) option 1 needs no further input, options 2 and 3 get a timeout input (default 1 hour or something similar) which will determine how long to run the verifier/fuzzer+verifier before exiting
2. prompt an LLM (Claude?) to propose several refactorings
3. use our relative comprehensibility models to pick several refactorings
4. run mutation-fuzzing (with user-given tests as input) and program equivalence verifier (most likely SMT solver) in parallel on refactorings for the amount of time specified by the user
    - if at any point either the fuzzer or the formal verifier fails, pick a new refactoring
    - if program verifier doesn't return an answer within time limit, return probabilistic measurement based on fuzzer's results
5. if the refactoring is semantically equivalent and more comprehensible according to our metrics, return refactored method