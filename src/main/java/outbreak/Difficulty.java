package outbreak;

public enum Difficulty {
    NORMAL(5), HARD(8);

    final int firstCases;  // spread over the whole city

    Difficulty(int firstCases) { this.firstCases = firstCases; }
}
