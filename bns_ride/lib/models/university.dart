class University {
  final int id;
  final String name;
  final String city;
  final List<String> emailDomains;

  const University({
    required this.id,
    required this.name,
    required this.city,
    this.emailDomains = const [],
  });

  factory University.fromJson(Map<String, dynamic> j) {
    return University(
      id: (j['id'] as num).toInt(),
      name: j['name'] as String,
      city: j['city'] as String,
      emailDomains: ((j['emailDomains'] as List?) ?? const [])
          .map((e) => e.toString())
          .toList(),
    );
  }
}
