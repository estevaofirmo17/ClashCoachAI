package br.com.clashcoachai;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

/** Post-processing for a fixed YOLO tensor [4 + classes][candidates]. */
public final class NeuralBoxes {
    private NeuralBoxes() {}
    public static final class Geometry {
        public final float left, top, width, height, maskLeft, maskTop, maskRight, maskBottom;
        public Geometry(float l,float t,float w,float h,float ml,float mt,float mr,float mb) {
            left=l;top=t;width=w;height=h;maskLeft=ml;maskTop=mt;maskRight=mr;maskBottom=mb;
        }
    }
    public static final class Hit {
        public final int label;
        public final float score,l,t,r,b; // normalized arena bounds, not screen coords
        public Hit(int label,float score,float l,float t,float r,float b) {
            this.label=label;this.score=score;this.l=l;this.t=t;this.r=r;this.b=b;
        }
        public float x(){return (l+r)/2;}
        public float y(){return (t+b)/2;}
    }
    static float area(float l,float t,float r,float b) {
        return Math.max(0,r-l)*Math.max(0,b-t);
    }
    public static float iou(Hit a, Hit b) {
        float v=area(Math.max(a.l,b.l),Math.max(a.t,b.t),Math.min(a.r,b.r),Math.min(a.b,b.b));
        return v/Math.max(1e-9f,area(a.l,a.t,a.r,a.b)+area(b.l,b.t,b.r,b.b)-v);
    }
    public static List<Hit> decode(float[][] raw, Geometry g, int classes, float threshold) {
        if(raw.length!=classes+4 || g.width<=0 || g.height<=0) throw new IllegalArgumentException("Tensor incompatível");
        int n=raw[0].length;
        if(n==0 || n>40000) throw new IllegalArgumentException("Tensor incompatível");
        for(float[] row:raw) if(row.length!=n) throw new IllegalArgumentException("Tensor irregular");
        List<Hit> candidates=new ArrayList<>();
        for(int i=0;i<n;i++) {
            int label=-1;
            float score=threshold;
            for(int c=0;c<classes;c++) {
                float v=raw[c+4][i];
                if(Float.isFinite(v) && v>score && v<=1.001f) {score=v;label=c;}
            }
            if(label<0) continue;
            float cx=raw[0][i],cy=raw[1][i],w=raw[2][i],h=raw[3][i];
            if(!Float.isFinite(cx)||!Float.isFinite(cy)||!Float.isFinite(w)||!Float.isFinite(h)||w<=0||h<=0) continue;
            if(cx<g.left || cx>g.left+g.width || cy<g.top || cy>g.top+g.height) continue;
            float l=Math.max(g.left,cx-w/2),t=Math.max(g.top,cy-h/2);
            float r=Math.min(g.left+g.width,cx+w/2),b=Math.min(g.top+g.height,cy+h/2);
            float a=area(l,t,r,b);
            if(a<6) continue;
            if(g.maskRight>g.maskLeft && g.maskBottom>g.maskTop) {
                float o=area(Math.max(l,g.maskLeft),Math.max(t,g.maskTop),Math.min(r,g.maskRight),Math.min(b,g.maskBottom));
                // Do not infer objects in regions covered by the floating panel.
                if(o/a>0.10f|| (cx>=g.maskLeft&&cx<=g.maskRight&&cy>=g.maskTop&&cy<=g.maskBottom)) continue;
            }
            candidates.add(new Hit(label,score,(l-g.left)/g.width,(t-g.top)/g.height,(r-g.left)/g.width,(b-g.top)/g.height));
        }
        candidates.sort(Comparator.comparingDouble((Hit h)->h.score).reversed());
        List<Hit> out=new ArrayList<>();
        for(Hit hit:candidates) {
            boolean suppressed=false;
            for(Hit kept:out) {
                if(kept.label==hit.label && iou(kept,hit)>0.45f) {suppressed=true;break;}
            }
            if(!suppressed) out.add(hit);
            if(out.size()>=100) break;
        }
        return out;
    }
}
