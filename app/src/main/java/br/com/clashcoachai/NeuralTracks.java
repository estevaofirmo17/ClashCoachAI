package br.com.clashcoachai;

import java.util.ArrayList;
import java.util.List;
import java.util.HashSet;
import java.util.Set;

/** Short-lived track identifiers. Only current detector observations are returned. */
public final class NeuralTracks {
    public static final class Track {
        public final int id;
        public NeuralBoxes.Hit hit;
        public long lastSeen;
        public int sightings=1;
        Track(int id,NeuralBoxes.Hit hit,long ts) {this.id=id;this.hit=hit;this.lastSeen=ts;}
    }
    private final List<Track> tracks = new ArrayList<>();
    private int nextId=1;
    public void reset(){tracks.clear();nextId=1;}
    public List<Track> update(List<NeuralBoxes.Hit> hits,long now) {
        tracks.removeIf(t->now-t.lastSeen>5500);
        List<Track> visible=new ArrayList<>();
        Set<Integer> used=new HashSet<>();
        for(NeuralBoxes.Hit hit:hits) {
            Track best=null;float dist=Float.MAX_VALUE;
            for(Track t:tracks) {
                if(used.contains(t.id)||t.hit.label!=hit.label) continue;
                float dx=t.hit.x()-hit.x(),dy=t.hit.y()-hit.y();
                float d=(float)Math.hypot(dx,dy);
                float max=0.055f+Math.min(0.12f,(now-t.lastSeen)*0.00004f);
                if(d<=max && d<dist) {dist=d;best=t;}
            }
            if(best==null) {best=new Track(nextId++,hit,now);tracks.add(best);}
            else {best.hit=hit;best.lastSeen=now;best.sightings++;}
            used.add(best.id);visible.add(best);
        }
        return visible;
    }
}
