class ChatMessage {
  final int id;
  final bool mine;
  final String text;
  final DateTime createdAt;

  const ChatMessage({
    required this.id,
    required this.mine,
    required this.text,
    required this.createdAt,
  });

  factory ChatMessage.fromJson(Map<String, dynamic> j) {
    return ChatMessage(
      id: (j['id'] as num).toInt(),
      mine: j['mine'] as bool? ?? false,
      text: j['text'] as String,
      createdAt: DateTime.parse(j['createdAt'] as String),
    );
  }
}

class ChatThread {
  final bool open;
  final String? closedReason;
  final String partnerName;
  final int? partnerId;
  final List<ChatMessage> messages;

  const ChatThread({
    required this.open,
    required this.closedReason,
    required this.partnerName,
    required this.partnerId,
    required this.messages,
  });

  factory ChatThread.fromJson(Map<String, dynamic> j) {
    return ChatThread(
      open: j['open'] as bool? ?? false,
      closedReason: j['closedReason'] as String?,
      partnerName: (j['partnerName'] as String?) ?? '',
      partnerId: (j['partnerId'] as num?)?.toInt(),
      messages: ((j['messages'] as List?) ?? const [])
          .map((e) => ChatMessage.fromJson(e as Map<String, dynamic>))
          .toList(),
    );
  }
}
