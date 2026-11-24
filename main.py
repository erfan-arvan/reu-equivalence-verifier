import sys
import time
import tree_sitter_java as tsjava
from tree_sitter import Language, Parser

def checkEquivalence(filepath1, filepath2, runtime):
    # program takes in path to file1, path to file2, time to run
    starttime = time.time()

    return ("INCONCLUSIVE", None)

if __name__ == "__main__":
    if len(sys.argv) >= 3:
        file1 = sys.argv[1]
        file2 = sys.argv[2]
        timeout = int(sys.argv[3]) if len(sys.argv) > 3 else 60
        result = checkEquivalence(file1, file2, timeout)
        print(f"{result}")
    else:
        print("Usage: python main.py <file1.java> <file2.java> [timeout in seconds]. Returns (equivalence_result, reason). equivalence_result = 'EQUIVALENT', 'INCONCLUSIVE'")
