package com.example.fieldvisittracker;

import android.Manifest;
import android.app.*;
import android.os.*;
import android.content.*;
import android.content.pm.PackageManager;
import android.database.Cursor;
import android.database.sqlite.*;
import android.graphics.Color;
import android.location.*;
import android.view.*;
import android.webkit.WebView;
import android.widget.*;
import java.text.*;
import java.util.*;

public class MainActivity extends Activity {
    static final double BRANCH_LAT=13.0692, BRANCH_LON=80.1690;
    DB db; LocationManager lm; Location last;
    LinearLayout root; TextView title;
    final String[] TYPES={"New Customer","Existing Customer","Prospective Customer","Other"};
    final String[] PURPOSES={"Loan Canvassing","Customer Visit","NPA Recovery","Deposit Mobilization","KYC / CKYC","Other"};

    public void onCreate(Bundle b){super.onCreate(b); db=new DB(this); lm=(LocationManager)getSystemService(LOCATION_SERVICE); showHome();}

    TextView tv(String s,int sp){ TextView t=new TextView(this); t.setText(s); t.setTextSize(sp); t.setTextColor(Color.DKGRAY); t.setPadding(16,12,16,12); return t; }
    Button btn(String s){ Button b=new Button(this); b.setText(s); return b; }
    void base(String name){ root=new LinearLayout(this); root.setOrientation(LinearLayout.VERTICAL);
        title=tv(name,22); title.setTextColor(Color.rgb(21,101,192)); root.addView(title);
        setContentView(root);
    }
    void showHome(){
        base("Field Visit Tracker");
        Button n=btn("➕ New Visit"); n.setOnClickListener(v->newVisit()); root.addView(n);
        Button today=btn("📋 Today's Visits"); today.setOnClickListener(v->list(true)); root.addView(today);
        Button hist=btn("🔎 Visit History"); hist.setOnClickListener(v->list(false)); root.addView(hist);
        Button map=btn("📍 Visit Map"); map.setOnClickListener(v->map()); root.addView(map);
        Button sum=btn("📊 Visit Summary"); sum.setOnClickListener(v->summary()); root.addView(sum);
    }
    void newVisit(){
        base("New Visit");
        EditText customer=new EditText(this); customer.setHint("Customer Name"); root.addView(customer);
        Spinner type=new Spinner(this); type.setAdapter(new ArrayAdapter<String>(this,android.R.layout.simple_spinner_dropdown_item,TYPES)); root.addView(type);
        Spinner purpose=new Spinner(this); purpose.setAdapter(new ArrayAdapter<String>(this,android.R.layout.simple_spinner_dropdown_item,PURPOSES)); root.addView(purpose);
        TextView start=tv("Start Time: "+now(),16); root.addView(start);
        TextView loc=tv("Location: Capturing GPS…",16); root.addView(loc);
        TextView dist=tv("Distance from Branch: calculating…",16); root.addView(dist);
        EditText remarks=new EditText(this); remarks.setHint("Remarks"); remarks.setMinLines(3); root.addView(remarks);
        Button save=btn("Save Visit"); root.addView(save);
        requestGPS(loc,dist);
        save.setOnClickListener(v->{
            if(customer.getText().toString().trim().isEmpty()){customer.setError("Required"); return;}
            if(last==null){Toast.makeText(this,"Waiting for GPS location",Toast.LENGTH_SHORT).show(); return;}
            String id=UUID.randomUUID().toString().substring(0,8).toUpperCase();
            long row=db.insert(id,customer.getText().toString(),type.getSelectedItem().toString(),purpose.getSelectedItem().toString(),
                    now(),last.getLatitude(),last.getLongitude(),distKm(last),remarks.getText().toString());
            Toast.makeText(this,"Visit saved: "+id,Toast.LENGTH_SHORT).show();
            showHome();
        });
    }
    void requestGPS(TextView loc,TextView dist){
        if(Build.VERSION.SDK_INT>=23 && checkSelfPermission(Manifest.permission.ACCESS_FINE_LOCATION)!=PackageManager.PERMISSION_GRANTED){
            requestPermissions(new String[]{Manifest.permission.ACCESS_FINE_LOCATION},10); return;
        }
        try{
            lm.requestLocationUpdates(LocationManager.GPS_PROVIDER,1000,1,new LocationListener(){
                public void onLocationChanged(Location l){last=l; loc.setText(String.format(Locale.US,"Location: %.6f, %.6f",l.getLatitude(),l.getLongitude())); dist.setText(String.format(Locale.US,"Distance from Branch: %.2f km",distKm(l)));}
            });
            Location l=lm.getLastKnownLocation(LocationManager.GPS_PROVIDER); if(l!=null){last=l; loc.setText(String.format(Locale.US,"Location: %.6f, %.6f",l.getLatitude(),l.getLongitude())); dist.setText(String.format(Locale.US,"Distance from Branch: %.2f km",distKm(l)));}
        }catch(Exception e){loc.setText("Location permission/provider unavailable");}
    }
    double distKm(Location l){ double R=6371.0, p1=Math.toRadians(BRANCH_LAT),p2=Math.toRadians(l.getLatitude()),dlat=Math.toRadians(l.getLatitude()-BRANCH_LAT),dlon=Math.toRadians(l.getLongitude()-BRANCH_LON);
        double a=Math.sin(dlat/2)*Math.sin(dlat/2)+Math.cos(p1)*Math.cos(p2)*Math.sin(dlon/2)*Math.sin(dlon/2); return R*2*Math.atan2(Math.sqrt(a),Math.sqrt(1-a)); }
    String now(){return new SimpleDateFormat("yyyy-MM-dd HH:mm:ss",Locale.getDefault()).format(new Date());}

    void list(boolean today){
        base(today?"Today's Visits":"Visit History");
        Cursor c=db.query(today); if(c.getCount()==0){root.addView(tv("No visits found.",16)); return;}
        while(c.moveToNext()){
            String id=c.getString(0), customer=c.getString(1), purpose=c.getString(3), start=c.getString(4);
            TextView item=tv(customer+"  •  "+purpose+"\n"+start+"\nDistance: "+String.format(Locale.US,"%.2f km",c.getDouble(7)),16);
            item.setBackgroundColor(Color.WHITE); item.setPadding(16,18,16,18); root.addView(item);
            Button finish=btn("Finish Visit"); root.addView(finish);
            String rowid=id; finish.setOnClickListener(v->{db.finish(rowid,now()); Toast.makeText(this,"End time recorded",Toast.LENGTH_SHORT).show(); list(today);});
        }
        c.close();
    }
    void summary(){
        base("Visit Summary");
        int count=db.countToday(); double d=db.distanceToday();
        root.addView(tv("Today's Visits: "+count,20));
        root.addView(tv(String.format(Locale.US,"Total recorded distance: %.2f km",d),20));
        root.addView(tv("Branch: 13.0692, 80.1690",16));
    }
    void map(){
        base("Visit Map");
        WebView w=new WebView(this); w.getSettings().setJavaScriptEnabled(true);
        Cursor c=db.query(false); StringBuilder markers=new StringBuilder();
        while(c.moveToNext()) markers.append(String.format(Locale.US,"L.marker([%f,%f]).addTo(map).bindPopup('%s');",c.getDouble(5),c.getDouble(6),c.getString(1).replace("'","")));
        c.close();
        String html="<html><head><meta name='viewport' content='width=device-width,initial-scale=1'><link rel='stylesheet' href='https://unpkg.com/leaflet@1.9.4/dist/leaflet.css'/><script src='https://unpkg.com/leaflet@1.9.4/dist/leaflet.js'></script></head><body style='margin:0'><div id='map' style='height:100vh'></div><script>var map=L.map('map').setView(["+BRANCH_LAT+","+BRANCH_LON+"],12);L.tileLayer('https://{s}.tile.openstreetmap.org/{z}/{x}/{y}.png').addTo(map);"+markers+"</script></body></html>";
        w.loadDataWithBaseURL(null,html,"text/html","UTF-8",null); root.addView(w,new LinearLayout.LayoutParams(-1,0,1));
    }

    class DB extends SQLiteOpenHelper{
        DB(Context c){super(c,"visits.db",null,1);}
        public void onCreate(SQLiteDatabase d){d.execSQL("CREATE TABLE visits(id TEXT PRIMARY KEY,customer TEXT,type TEXT,purpose TEXT,start TEXT,lat REAL,lon REAL,distance REAL,remarks TEXT,end TEXT,date TEXT)");}
        public void onUpgrade(SQLiteDatabase d,int a,int b){}
        long insert(String id,String c,String t,String p,String s,double la,double lo,double di,String r){ContentValues v=new ContentValues();v.put("id",id);v.put("customer",c);v.put("type",t);v.put("purpose",p);v.put("start",s);v.put("lat",la);v.put("lon",lo);v.put("distance",di);v.put("remarks",r);v.put("date",new SimpleDateFormat("yyyy-MM-dd",Locale.getDefault()).format(new Date()));return getWritableDatabase().insert("visits",null,v);}
        void finish(String id,String e){ContentValues v=new ContentValues();v.put("end",e);getWritableDatabase().update("visits",v,"id=?",new String[]{id});}
        Cursor query(boolean today){return getReadableDatabase().query("visits",null,today?"date=?":null,today?new String[]{new SimpleDateFormat("yyyy-MM-dd",Locale.getDefault()).format(new Date())}:null,null,null,"date DESC,start DESC");}
        int countToday(){Cursor c=query(true);int n=c.getCount();c.close();return n;}
        double distanceToday(){Cursor c=query(true);double s=0;while(c.moveToNext())s+=c.getDouble(c.getColumnIndexOrThrow("distance"));c.close();return s;}
    }
}