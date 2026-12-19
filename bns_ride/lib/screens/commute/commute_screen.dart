import 'dart:async';
import 'dart:math' as math;
import 'package:flutter/services.dart';
import 'package:flutter/foundation.dart';
import 'package:flutter/material.dart';
import '../../core/widgets/app_card.dart';
import '../../core/widgets/primary_button.dart';
import '../../services/api_service.dart';
// added: real GPS (geolocator) and a map of the public meeting points
import 'package:google_maps_flutter/google_maps_flutter.dart';
import '../../core/widgets/map_card.dart';
import '../../services/location_service.dart';

const days = ['Monday','Tuesday','Wednesday','Thursday','Friday','Saturday','Sunday'];
String clock(String value) => value.contains('T') ? value.split('T').last.substring(0,5) : value.substring(0,5);
String dayOf(DateTime d) => d.toIso8601String().split('T').first;
String problem(Object e) => e is ApiException ? e.message : 'Cannot reach the server. Please retry.';

class CommuteEditor extends StatefulWidget {
  final Map<String,dynamic> data;
  final bool driver;
  final Future<void> Function() onSave;
  final VoidCallback? onLogout;
  const CommuteEditor({super.key,required this.data,required this.driver,required this.onSave,this.onLogout});
  @override State<CommuteEditor> createState()=>_CommuteEditorState();
}

class _CommuteEditorState extends State<CommuteEditor> {
  late final Map<String,dynamic> s;
  bool busy=false;
  String? error;
  List get slots=>s['lectures'];
  @override void initState(){
    super.initState();
    s={'stop':widget.data['stops'].first,'early':10,'late':10,'waitMinutes':60,'flex':30,
      'seats':1,'detour':15,'offer':false,...?widget.data['schedule'] as Map<String,dynamic>?};
    for(final key in ['lectures','via','skipped']) {
      s[key]=List.of(s[key]??[]);
    }
  }
  // added: where the user is (from GPS) and whether a lookup is running, for the map
  LatLng? here;
  bool locating=false;
  // the stops are only a few km apart; a position farther than this from every stop is not
  // a real Birzeit position (on the Android emulator it is usually California)
  static const double maxStopDistanceKm=40;

  /// A fresh GPS fix through geolocator (asks for permission, handles a disabled GPS). The
  /// native last-known lookup that was used before is kept as a fallback on Android: it only
  /// returns a position another app obtained in the last 5 minutes, which is why it often
  /// answered "No recent location".
  Future<(List<double>?, LocationProblem?)> position() async {
    final r = await LocationService.current();
    final p = r.position;
    if (p != null) return (<double>[p.latitude, p.longitude], null);
    if (r.problem == LocationProblem.unavailable && !kIsWeb && defaultTargetPlatform==TargetPlatform.android) {
      try {
        final point = await const MethodChannel('bns/meeting-point').invokeListMethod<double>('locate');
        if (point != null && point.length == 2) return (point, null);
      } catch (_) {}
    }
    return (null, r.problem);
  }

  Future<void> nearest() async {
    if (locating) return;
    setState(()=>locating=true);
    try {
      final (point, locationProblem) = await position();
      if (!mounted) return;
      if (point == null) {
        if (locationProblem != null && locationProblem != LocationProblem.unavailable) {
          // GPS off or permission denied: say so, with a Settings button
          LocationService.showProblem(context, locationProblem);
        } else {
          ScaffoldMessenger.of(context).showSnackBar(const SnackBar(content:Text('No location yet. Choose a meeting point on the map or in the list below.')));
        }
        return;
      }
      setState(()=>here=LatLng(point[0], point[1]));
      final points = widget.data['points'];
      double distance(String name) {
        final lat = (points[name]['lat'] - point[0]) * 111.2;
        final lon = (points[name]['lon'] - point[1]) * 94.4;
        return lat*lat + lon*lon;
      }
      final stops = List<String>.from(widget.data['stops'])..sort((a,b)=>distance(a).compareTo(distance(b)));
      final km = math.sqrt(distance(stops.first));
      if (km > maxStopDistanceKm) {
        ScaffoldMessenger.of(context).showSnackBar(SnackBar(content:Text(
          'Your location is ${km.round()} km from the nearest Birzeit stop, so no stop was chosen. '
          'Choose your meeting point on the map. (On an emulator, set the location in Extended controls → Location.)')));
        return;
      }
      setState(()=>s['stop']=stops.first);
      ScaffoldMessenger.of(context).showSnackBar(SnackBar(content:Text(
        'Nearest public stop: ${stops.first} (${km < 1 ? '${(km*1000).round()} m' : '${km.toStringAsFixed(1)} km'} away)')));
    } catch (_) {
      if(mounted) ScaffoldMessenger.of(context).showSnackBar(const SnackBar(content:Text('Choose your meeting point below.')));
    } finally {
      if (mounted) setState(()=>locating=false);
    }
  }

  /// The public meeting points on a map; tap a marker to choose it (added).
  Widget stopsMap() {
    final points = widget.data['points'];
    final markers = <Marker>{};
    if (points is Map) {
      for (final entry in points.entries) {
        final name = entry.key.toString();
        final p = entry.value;
        if (p is! Map || p['lat'] == null || p['lon'] == null) continue;
        final at = LatLng((p['lat'] as num).toDouble(), (p['lon'] as num).toDouble());
        final campus = !(widget.data['stops'] as List).contains(name);
        final selected = name == s['stop'];
        markers.add(Marker(
          markerId: MarkerId('stop-$name'),
          position: at,
          infoWindow: InfoWindow(title: name, snippet: campus ? 'Campus' : (selected ? 'Your meeting point' : 'Tap to choose')),
          icon: BitmapDescriptor.defaultMarkerWithHue(campus
              ? BitmapDescriptor.hueRed
              : (selected ? BitmapDescriptor.hueGreen : BitmapDescriptor.hueAzure)),
          onTap: campus ? null : ()=>setState(()=>s['stop']=name),
        ));
      }
    }
    final me = here;
    if (me != null) {
      markers.add(mapMarker('me', me, 'You are here', BitmapDescriptor.hueViolet));
    }
    return MapCard(markers: markers, height: 230, showMyLocation: me != null);
  }
  Future<void> addLecture() async {
    int? day=await showDialog<int>(context:context,builder:(ctx)=>SimpleDialog(
      title:const Text('Which day?'),children:[for(final n in [7,1,2,3,4,5,6])
        SimpleDialogOption(onPressed:()=>Navigator.pop(ctx,n),child:Text(days[n-1]))]));
    if(day==null || !mounted)return;
    final start=await showTimePicker(context:context,initialTime:const TimeOfDay(hour:9,minute:0),helpText:'Lecture starts');
    if(start==null || !mounted)return;
    final end=await showTimePicker(context:context,initialTime:TimeOfDay(hour:(start.hour+1)%24,minute:start.minute),helpText:'Lecture ends');
    if(end==null || !mounted)return;
    String format(TimeOfDay t)=>'${t.hour.toString().padLeft(2,'0')}:${t.minute.toString().padLeft(2,'0')}';
    setState(()=>slots.add({'day':day,'start':format(start),'end':format(end)}));
  }
  Future<void> save() async {
    setState((){busy=true;error=null;});
    try{
      await ApiService.saveCommute(s);
      await widget.onSave();
      if(mounted && widget.onLogout==null) Navigator.pop(context,true);
    } catch(e){if(mounted)setState(()=>error=problem(e));}
    finally{if(mounted)setState(()=>busy=false);}
  }
  Widget number(String key,String label,int max,{int min=0})=>Row(children:[
    Expanded(child:Text(label)),IconButton(onPressed:s[key]>min?()=>setState(()=>s[key]--):null,icon:const Icon(Icons.remove)),
    Text('${s[key]}'),IconButton(onPressed:s[key]<max?()=>setState(()=>s[key]++):null,icon:const Icon(Icons.add))]);
  @override Widget build(BuildContext context)=>Scaffold(
    appBar:AppBar(title:const Text('My weekly timetable'),actions:[if(widget.onLogout!=null)
      IconButton(onPressed:widget.onLogout,icon:const Icon(Icons.logout))]),
    body:ListView(padding:const EdgeInsets.all(16),children:[
      AppCard(child:Column(crossAxisAlignment:CrossAxisAlignment.start,children:[
        Text('Birzeit University · Main campus',style:Theme.of(context).textTheme.titleMedium),
        const Text('Add your lectures once. Your first and last class set each day’s commute.'),
        for(final l in slots) ListTile(contentPadding:EdgeInsets.zero,title:Text(days[l['day']-1]),
          subtitle:Text('${clock(l['start'])} – ${clock(l['end'])}'),
          trailing:IconButton(icon:const Icon(Icons.delete_outline),onPressed:()=>setState(()=>slots.remove(l)))),
        OutlinedButton.icon(onPressed:addLecture,icon:const Icon(Icons.add),label:const Text('Add a weekly lecture')),
        for(final date in s['skipped']) InputChip(label:Text('Away · $date'),onDeleted:()=>setState(()=>s['skipped'].remove(date))),
        TextButton(onPressed:()async{
          final now=DateTime.now();
          final date=await showDatePicker(context:context,firstDate:now,lastDate:now.add(const Duration(days:365)));
          if(date!=null && mounted && !s['skipped'].contains(dayOf(date)))setState(()=>s['skipped'].add(dayOf(date)));
        },child:const Text('Skip a commute date')),
      ])),const SizedBox(height:12),
      AppCard(child:Column(crossAxisAlignment:CrossAxisAlignment.start,children:[
        const Text('Preferred public meeting point'),
        const SizedBox(height:8),
        if(!kIsWeb) stopsMap(),
        if(!kIsWeb)
          TextButton.icon(onPressed:locating?null:nearest,
            icon:locating?const SizedBox(width:16,height:16,child:CircularProgressIndicator(strokeWidth:2)):const Icon(Icons.my_location),
            label:Text(locating?'Finding your location…':'Use nearby public stop')),
        DropdownButton<String>(isExpanded:true,value:s['stop'],items:[for(final stop in widget.data['stops'])
          DropdownMenuItem<String>(value:stop,child:Text(stop))],onChanged:(v)=>setState(()=>s['stop']=v)),
        number('early','Arrive before class (min)',180),number('late','Leave after class (min)',180),
        number('flex','Time flexibility (min)',120),number('waitMinutes','Maximum campus wait (min)',180),
        if(widget.driver)...[
          SwitchListTile(title:const Text('Offer weekly rides'),value:s['offer'],onChanged:(v)=>setState(()=>s['offer']=v)),
          number('seats','Passenger seats',8,min:1),number('detour','Maximum detour (min)',90),
          const Text('Public stops you can serve along your route'),
          Wrap(spacing:6,children:[for(final stop in widget.data['stops']) if(stop!=s['stop'])
            FilterChip(label:Text(stop),selected:s['via'].contains(stop),onSelected:(v)=>setState((){
              if(v){s['via'].add(stop);}else{s['via'].remove(stop);}
            }))]),
        ],
      ])),if(error!=null)Text(error!,style:TextStyle(color:Theme.of(context).colorScheme.error)),
      const SizedBox(height:16),PrimaryButton(label:'Save weekly timetable',onPressed:slots.isEmpty?null:save,loading:busy)
    ]));
}

class CommuteScreen extends StatefulWidget {
  final Map<String,dynamic> data;
  final bool driver;
  final Future<void> Function() onSave;
  const CommuteScreen({super.key,required this.data,required this.driver,required this.onSave});
  @override State<CommuteScreen> createState()=>_CommuteScreenState();
}
class _CommuteScreenState extends State<CommuteScreen>{
  late Future<List<dynamic>> rides;
  Timer? timer;
  late Future<List<dynamic>> partners;
  bool busy=false;
  @override void initState(){super.initState();rides=ApiService.weeklySuggestions(); partners=ApiService.commutePartners();
    timer=Timer.periodic(const Duration(minutes:1),(_){if(mounted && !busy && ModalRoute.of(context)?.isCurrent==true)refresh();});
  }
  @override void dispose(){timer?.cancel();super.dispose();}
  void refresh()=>setState((){rides=ApiService.weeklySuggestions();partners=ApiService.commutePartners();});
  Future<void> request(List matches,{bool repeat=false})async{
    setState(()=>busy=true);
    int sent=0;
    try{
      for(final ride in matches){await ApiService.requestSuggestion(ride,repeat:repeat);sent++;}
      if(mounted)ScaffoldMessenger.of(context).showSnackBar(SnackBar(content:Text('$sent sent for driver approval')));
    }catch(e){if(mounted)ScaffoldMessenger.of(context).showSnackBar(SnackBar(content:Text('$sent sent. ${problem(e)}')));}
    finally{if(mounted){setState(()=>busy=false);refresh();}}
  }
  @override Widget build(BuildContext context)=>Scaffold(
    appBar:AppBar(title:const Text('Weekly commute'),actions:[IconButton(onPressed:refresh,icon:const Icon(Icons.refresh))]),
    body:ListView(padding:const EdgeInsets.all(16),children:[
      AppCard(onTap:()async{
        await Navigator.push(context,MaterialPageRoute(builder:(_)=>CommuteEditor(data:widget.data,driver:widget.driver,onSave:widget.onSave)));
        if(mounted)refresh();
      },child:const ListTile(leading:Icon(Icons.calendar_month),title:Text('Birzeit timetable'),subtitle:Text('Edit lectures, meeting point and preferences'),trailing:Icon(Icons.edit_outlined))),
      FutureBuilder<List<dynamic>>(future:partners,builder:(context,snapshot)=>Column(children:[
        for(final p in snapshot.data??[]) ListTile(title:Text("Weekly with ${p['driver']}"),
          subtitle:Text("${days[p['weekday']-1]} · ${p['inbound']?'To campus':'From campus'} · through ${p['untilDate']}"),
          trailing:TextButton(onPressed:()async{
            try{await ApiService.stopPartner(p['id']);if(mounted)refresh();}
            catch(e){if(mounted)ScaffoldMessenger.of(context).showSnackBar(SnackBar(content:Text(problem(e))));}
          },child:const Text('Stop')))
      ])),
      const SizedBox(height:16),Text('Suggested rides this week',style:Theme.of(context).textTheme.titleLarge),
      FutureBuilder<List<dynamic>>(future:rides,builder:(context,snapshot){
        if(snapshot.connectionState!=ConnectionState.done)return const Center(child:CircularProgressIndicator());
        if(snapshot.hasError)return TextButton(onPressed:refresh,child:Text('${problem(snapshot.error!)} Retry'));
        final list=snapshot.data??[];
        if(list.isEmpty)return const AppCard(child:Text('No compatible rides this week. Suggestions update when students offer matching routes.'));
        return Column(children:[for(final r in list) Padding(padding:const EdgeInsets.only(top:12),child:AppCard(
          child:Column(crossAxisAlignment:CrossAxisAlignment.start,children:[
            Text("${r['date']} · ${r['inbound']?'To campus':'From campus'}",style:Theme.of(context).textTheme.titleMedium),
            Text("${r['driver']} · ${r['seats']} seats · ${r['plan']['score']}% match"),
            Text("Pickup ${clock(r['plan']['pickup'])} · ${r['inbound']?r['stop']:'Birzeit campus'}"),
            Text("Arrive ${clock(r['plan']['arrival'])} · ${r['inbound']?'Birzeit campus':r['stop']}"),
            Text("Detour ${r['plan']['detourMinutes']} min · ${r['plan']['extraKm'].toStringAsFixed(1)} km"),
            Text(r['estimated']?'Approximate travel times':'Road-based travel estimates'),
            TextButton(onPressed:busy?null:()=>request([r]),child:const Text('Request seat')),
            TextButton(onPressed:busy?null:()=>request([r],repeat:true),child:const Text('Request this weekday for 16 weeks')),
            if(list.where((x)=>x['driverId']==r['driverId'] && x['inbound']==r['inbound']).length>1 &&
               identical(r,list.firstWhere((x)=>x['driverId']==r['driverId'] && x['inbound']==r['inbound'])))
              TextButton(onPressed:busy?null:()=>request(list.where((x)=>x['driverId']==r['driverId'] && x['inbound']==r['inbound']).toList()),
                child:const Text('Request all matching days this week')),
          ])))]);
      })
    ]));
}
