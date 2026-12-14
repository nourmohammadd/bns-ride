import 'dart:async';
import 'package:flutter/material.dart';
import 'package:flutter/services.dart';
import '../../core/theme/app_colors.dart';
import '../../core/theme/app_text.dart';
import '../../core/utils/format.dart';
import '../../core/widgets/message_banner.dart';
import '../../models/chat.dart';
import '../../services/api_service.dart';
import '../../services/session_service.dart';
import '../auth/login_screen.dart';
import '../../core/widgets/report_sheet.dart';

// Arabic glyph fallback. Ignored safely if the font is not bundled.
const _fallback = ['NotoNaskhArabic'];

// The first strong letter decides the direction, like WhatsApp does.
bool _isRtl(String s) {
  for (final r in s.runes) {
    if ((r >= 0x0590 && r <= 0x08FF) ||
        (r >= 0xFB1D && r <= 0xFDFF) ||
        (r >= 0xFE70 && r <= 0xFEFF)) {
      return true;
    }
    if ((r >= 0x41 && r <= 0x5A) || (r >= 0x61 && r <= 0x7A)) return false;
  }
  return false;
}

class ChatScreen extends StatefulWidget {
  final int bookingId;
  final String partnerName;
  final bool partnerIsPassenger;

  const ChatScreen({
    super.key,
    required this.bookingId,
    required this.partnerName,
    required this.partnerIsPassenger,
  });

  @override
  State<ChatScreen> createState() => _ChatScreenState();
}

class _ChatScreenState extends State<ChatScreen> {
  final _input = TextEditingController();
  final _scroll = ScrollController();

  List<ChatMessage> _messages = [];
  bool _open = true;
  String? _closedReason;
  bool _loading = true;
  bool _sending = false;
  bool _canSend = false;
  bool _inputRtl = false;
  String? _error;
  Timer? _timer;

  int get _lastId => _messages.isEmpty ? 0 : _messages.last.id;

  @override
  void initState() {
    super.initState();
    _fetch(initial: true);
    _timer = Timer.periodic(const Duration(seconds: 4), (_) => _fetch());
  }

  @override
  void dispose() {
    _timer?.cancel();
    _input.dispose();
    _scroll.dispose();
    super.dispose();
  }

  Future<void> _goToLogin() async {
    await SessionService.clear();
    if (!mounted) return;
    Navigator.pushAndRemoveUntil(
      context,
      MaterialPageRoute(builder: (_) => const LoginScreen()),
      (route) => false,
    );
  }

  void _snack(String text) {
    ScaffoldMessenger.of(context).showSnackBar(SnackBar(content: Text(text)));
  }

  void _scrollToBottom() {
    WidgetsBinding.instance.addPostFrameCallback((_) {
      if (!_scroll.hasClients) return;
      _scroll.animateTo(
        _scroll.position.maxScrollExtent,
        duration: const Duration(milliseconds: 200),
        curve: Curves.easeOut,
      );
    });
  }

  void _merge(List<ChatMessage> incoming) {
    final known = _messages.map((m) => m.id).toSet();
    final fresh = incoming.where((m) => !known.contains(m.id)).toList();
    if (fresh.isEmpty) return;
    _messages = [..._messages, ...fresh]..sort((a, b) => a.id.compareTo(b.id));
  }

  Future<void> _fetch({bool initial = false}) async {
    try {
      final thread = await ApiService.chat(
        widget.bookingId,
        after: initial ? 0 : _lastId,
      );
      if (!mounted) return;
      final before = _messages.length;
      setState(() {
        _merge(thread.messages);
        _open = thread.open;
        _closedReason = thread.closedReason;
        _error = null;
      });
      if (!thread.open) _timer?.cancel();
      if (initial || _messages.length != before) _scrollToBottom();
    } on ApiException catch (e) {
      if (e.statusCode == 401) {
        await _goToLogin();
        return;
      }
      if (mounted && initial) setState(() => _error = e.message);
    } catch (_) {
      if (mounted && initial) {
        setState(() => _error = 'Cannot reach the server. Is it running?');
      }
    } finally {
      if (mounted && initial) setState(() => _loading = false);
    }
  }

  Future<void> _send() async {
    final text = _input.text.trim();
    if (text.isEmpty || _sending) return;

    setState(() => _sending = true);
    try {
      final m = await ApiService.sendMessage(widget.bookingId, text);
      if (!mounted) return;
      _input.clear();
      setState(() {
        _merge([m]);
        _canSend = false;
        _inputRtl = false;
      });
      _scrollToBottom();
    } on ApiException catch (e) {
      if (e.statusCode == 401) {
        await _goToLogin();
        return;
      }
      if (mounted) {
        _snack(e.message);
        _fetch();
      }
    } catch (_) {
      if (mounted) _snack('Cannot reach the server. Is it running?');
    } finally {
      if (mounted) setState(() => _sending = false);
    }
  }

  String _time(DateTime t) => '${two(t.hour)}:${two(t.minute)}';

  Widget _bubble(ChatMessage m) {
    final mine = m.mine;
    return Align(
      alignment: mine ? Alignment.centerRight : Alignment.centerLeft,
      child: GestureDetector(
        onLongPress: () async {
          await Clipboard.setData(ClipboardData(text: m.text));
          if (mounted) _snack('Message copied');
        },
        child: Container(
          constraints: BoxConstraints(
            maxWidth: MediaQuery.of(context).size.width * 0.78,
          ),
          margin: const EdgeInsets.only(bottom: 8),
          padding: const EdgeInsets.fromLTRB(14, 10, 14, 8),
          decoration: BoxDecoration(
            color: mine ? AppColors.primary : Colors.white,
            borderRadius: BorderRadius.only(
              topLeft: const Radius.circular(18),
              topRight: const Radius.circular(18),
              bottomLeft: Radius.circular(mine ? 18 : 4),
              bottomRight: Radius.circular(mine ? 4 : 18),
            ),
            border: mine ? null : Border.all(color: AppColors.border),
          ),
          child: Column(
            crossAxisAlignment: CrossAxisAlignment.end,
            mainAxisSize: MainAxisSize.min,
            children: [
              Text(
                m.text,
                textDirection: _isRtl(m.text)
                    ? TextDirection.rtl
                    : TextDirection.ltr,
                style: TextStyle(
                  color: mine ? Colors.white : AppColors.textDark,
                  fontSize: 15.5,
                  height: 1.35,
                  fontFamilyFallback: _fallback,
                ),
              ),
              const SizedBox(height: 4),
              Text(
                _time(m.createdAt),
                style: TextStyle(
                  fontSize: 10.5,
                  color: mine ? Colors.white70 : AppColors.textMuted,
                ),
              ),
            ],
          ),
        ),
      ),
    );
  }

  Widget _list() {
    if (_loading && _messages.isEmpty) {
      return const Center(child: CircularProgressIndicator());
    }
    if (_messages.isEmpty) {
      return Center(
        child: Padding(
          padding: const EdgeInsets.all(32),
          child: Text(
            _error ??
                'No messages yet.\nSay hi to ${widget.partnerName} and agree on the pickup point.',
            textAlign: TextAlign.center,
            style: AppText.caption,
          ),
        ),
      );
    }
    return ListView.builder(
      controller: _scroll,
      padding: const EdgeInsets.fromLTRB(16, 16, 16, 8),
      itemCount: _messages.length,
      itemBuilder: (_, i) => _bubble(_messages[i]),
    );
  }

  Widget _composer() {
    if (!_open) {
      return SafeArea(
        top: false,
        child: Padding(
          padding: const EdgeInsets.all(16),
          child: MessageBanner(message: _closedReason ?? 'This chat is closed'),
        ),
      );
    }
    return SafeArea(
      top: false,
      child: Padding(
        padding: const EdgeInsets.fromLTRB(12, 8, 12, 10),
        child: Row(
          crossAxisAlignment: CrossAxisAlignment.end,
          children: [
            Expanded(
              child: Container(
                padding: const EdgeInsets.symmetric(horizontal: 16),
                decoration: BoxDecoration(
                  color: Colors.white,
                  borderRadius: BorderRadius.circular(26),
                  border: Border.all(color: AppColors.border),
                ),
                child: TextField(
                  controller: _input,
                  minLines: 1,
                  maxLines: 5,
                  maxLength: 1000,
                  keyboardType: TextInputType.multiline,
                  textCapitalization: TextCapitalization.sentences,
                  textDirection: _inputRtl
                      ? TextDirection.rtl
                      : TextDirection.ltr,
                  style: const TextStyle(
                    fontSize: 15.5,
                    color: AppColors.textDark,
                    fontFamilyFallback: _fallback,
                  ),
                  onChanged: (v) {
                    final text = v.trim();
                    final rtl = _isRtl(v);
                    if (_canSend != text.isNotEmpty || _inputRtl != rtl) {
                      setState(() {
                        _canSend = text.isNotEmpty;
                        _inputRtl = rtl;
                      });
                    }
                  },
                  decoration: const InputDecoration(
                    hintText: 'Message',
                    counterText: '',
                    isDense: true,
                    filled: false,
                    border: InputBorder.none,
                    enabledBorder: InputBorder.none,
                    focusedBorder: InputBorder.none,
                    contentPadding: EdgeInsets.symmetric(vertical: 13),
                  ),
                ),
              ),
            ),
            const SizedBox(width: 8),
            SizedBox(
              width: 50,
              height: 50,
              child: IconButton.filled(
                onPressed: (_sending || !_canSend) ? null : _send,
                icon: _sending
                    ? const SizedBox(
                        width: 18,
                        height: 18,
                        child: CircularProgressIndicator(
                          strokeWidth: 2,
                          color: Colors.white,
                        ),
                      )
                    : const Icon(Icons.send_rounded, size: 22),
              ),
            ),
          ],
        ),
      ),
    );
  }

  Future<void> _report() async {
    final sent = await showReportSheet(
      context,
      bookingId: widget.bookingId,
      partnerName: widget.partnerName,
      reportingPassenger: widget.partnerIsPassenger,
    );
    if (!mounted || !sent) return;
    ScaffoldMessenger.of(context).showSnackBar(
      const SnackBar(content: Text('Thank you. Our team will look into it')),
    );
  }

  @override
  Widget build(BuildContext context) {
    return Scaffold(
      appBar: AppBar(
        actions: [
          IconButton(
            tooltip: 'Report a problem',
            icon: const Icon(Icons.flag_outlined),
            onPressed: _report,
          ),
        ],
        title: Column(
          crossAxisAlignment: CrossAxisAlignment.start,
          children: [
            Text(
              widget.partnerName,
              maxLines: 1,
              overflow: TextOverflow.ellipsis,
              style: const TextStyle(fontWeight: FontWeight.w700),
            ),
            Text(
              _open ? 'Trip chat' : 'Chat closed',
              style: const TextStyle(fontSize: 12, fontWeight: FontWeight.w400),
            ),
          ],
        ),
      ),
      body: Column(
        children: [
          Expanded(child: _list()),
          _composer(),
        ],
      ),
    );
  }
}
