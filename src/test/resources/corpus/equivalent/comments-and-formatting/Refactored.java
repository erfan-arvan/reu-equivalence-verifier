/** Same code, reformatted and commented. */
class Subject {

    // Clamp value into [low, high].
    int clamp(int value, int low, int high)
    {
        if (value < low) return low;   /* below the range */
        return Math.min(value,
                        high);
    }
}
