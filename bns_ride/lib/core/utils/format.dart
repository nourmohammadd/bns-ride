const _months = [
  'Jan',
  'Feb',
  'Mar',
  'Apr',
  'May',
  'Jun',
  'Jul',
  'Aug',
  'Sep',
  'Oct',
  'Nov',
  'Dec',
];

String two(int n) => n.toString().padLeft(2, '0');

String formatTripTime(DateTime d) =>
    '${_months[d.month - 1]} ${d.day} · ${two(d.hour)}:${two(d.minute)}';

String formatDate(DateTime d) => '${_months[d.month - 1]} ${d.day}, ${d.year}';

String toServerFormat(DateTime d) =>
    '${d.year}-${two(d.month)}-${two(d.day)}T${two(d.hour)}:${two(d.minute)}';
