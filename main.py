import tree_sitter_java as tsjava
from tree_sitter import Language, Parser
import sys
import time

def checkEquivalence(filepath1, filepath2, runtime):
    starttime = time.time()
    # program takes in path to file1, path to file2, time to run
    # translate file1
    # translate file2
    # put them into dafny template 
    # run clausetoinv on the resulting dafny program

    # if time over: return 0 # Failed to prove equivalence
    # else if dafny successfully verified: return 1 # Successfully proved equivalence
    # return 0 # Failed to prove equivalence
    return 0

if __name__ == "__main__":
    if len(sys.argv) >= 3:
        file1 = sys.argv[1]
        file2 = sys.argv[2]
        timeout = int(sys.argv[3])
        result = checkEquivalence(file1, file2, timeout)
        print(result)
    else:
        print("Usage: python main.py <file1.java> <file2.java> [timeout in seconds]")