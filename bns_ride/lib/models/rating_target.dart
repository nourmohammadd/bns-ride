class RatingTarget {
  final int userId;
  final String name;
  final String role;
  final bool rated;
  final int? score;

  const RatingTarget({
    required this.userId,
    required this.name,
    required this.role,
    required this.rated,
    required this.score,
  });

  factory RatingTarget.fromJson(Map<String, dynamic> j) {
    return RatingTarget(
      userId: (j['userId'] as num).toInt(),
      name: j['name'] as String,
      role: j['role'] as String,
      rated: j['rated'] as bool? ?? false,
      score: (j['score'] as num?)?.toInt(),
    );
  }
}
