package br.com.clashcoachai;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

/** Local visual matching only. Scores are pixel similarity, not probabilities. */
public final class TroopRecognition {
    private TroopRecognition() {}
    public static final int GRID = 10;
    public static final int MIN_SIZE = 12, MAX_SIZE = 54;
    // The first five IDs must retain their original order for v0.6.0 references.
    public static final int MAX_LABELS = 256;
    public static final String[] NAMES = {
        "Pirotécnica", "Valquíria", "Princesa", "Goblins", "Tesla",
        "Arqueiras", "Balão", "Bandida", "Bárbaros", "Bárbaros de Elite", "Bruxa",
        "Bruxa Sombria", "Canhão", "Cavaleiro", "Corredor", "Dragão Bebê", "Dragão Infernal",
        "Dragão Elétrico", "Esqueletos", "Exército de Esqueletos", "Executor", "Fantasma Real",
        "Gigante", "Gigante Real", "Gigante Esqueleto", "Goblins Lanceiros", "Golem",
        "Golem de Gelo", "Guardiões", "Lenhador", "Mago", "Mago de Gelo", "Mago Elétrico",
        "Mega Cavaleiro", "Mega Servo", "Mineiro", "Mini P.E.K.K.A", "Morcegos",
        "Mosqueteira", "P.E.K.K.A", "Príncipe", "Príncipe das Trevas", "Recrutas Reais",
        "Servos", "Torre de Bombas", "Torre Inferno", "Torre de Goblins"
    };

    public static final class Scene {
        public final int width, height;
        public final int[] pixels;
        public final int blockedLeft, blockedTop, blockedRight, blockedBottom;
        public Scene(int width, int height, int[] pixels, int l, int t, int r, int b) {
            this.width = width; this.height = height; this.pixels = pixels;
            blockedLeft=l; blockedTop=t; blockedRight=r; blockedBottom=b;
        }
        public boolean valid(int cx, int cy, int size) {
            if (size < MIN_SIZE || size > MAX_SIZE) return false;
            int l=cx-size/2, t=cy-size/2, r=l+size, b=t+size;
            if (l<0 || t<0 || r>width || b>height) return false;
            return blockedRight<=blockedLeft || blockedBottom<=blockedTop ||
                r<=blockedLeft || l>=blockedRight || b<=blockedTop || t>=blockedBottom;
        }
    }
    public static final class Template {
        public final int label, size;
        public final int[] pixels;
        Template(int label,int size,int[] pixels) { this.label=label; this.size=size; this.pixels=pixels; }
        public String encode() {
            StringBuilder s = new StringBuilder().append(label).append(':').append(size);
            for(int p:pixels) s.append(':').append(Integer.toHexString(p & 0xffffff));
            return s.toString();
        }
        public static Template decode(String s) {
            String[] parts=s.split(":");
            if(parts.length!=2+GRID*GRID) throw new IllegalArgumentException();
            int label=Integer.parseInt(parts[0]), size=Integer.parseInt(parts[1]);
            if(label<0 || label>=MAX_LABELS || size<MIN_SIZE || size>MAX_SIZE) throw new IllegalArgumentException();
            int[] p=new int[GRID*GRID];
            for(int i=0;i<p.length;i++) p[i]=Integer.parseInt(parts[i+2],16);
            return new Template(label,size,p);
        }
    }
    public static final class Hit {
        public final int label,x,y,size,similarity;
        Hit(int label,int x,int y,int size,int score) {
            this.label=label;this.x=x;this.y=y;this.size=size;this.similarity=score;
        }
    }

    public static Template learn(Scene s, int cx, int cy, int size, int label) {
        if(label<0 || label>=MAX_LABELS || !s.valid(cx,cy,size)) return null;
        int[] offsets=offsets(s.width,size), p=new int[GRID*GRID];
        int base=(cy-size/2)*s.width+cx-size/2;
        int lo=255,hi=0,sum=0,edge=0;
        for(int i=0;i<p.length;i++) {
            p[i]=s.pixels[base+offsets[i]] & 0xffffff;
            int lum=lum(p[i]); lo=Math.min(lo,lum);hi=Math.max(hi,lum);
            if(i%GRID!=0) {sum++;edge+=Math.abs(lum-lum(p[i-1]));}
            if(i>=GRID) {sum++;edge+=Math.abs(lum-lum(p[i-GRID]));}
        }
        // Reject nearly flat patches; this is not a semantic validation of the label.
        if(hi-lo<55 || edge<sum*12) return null;
        return new Template(label,size,p);
    }
    private static int lum(int p) {
        return (77*((p>>>16)&255)+150*((p>>>8)&255)+29*(p&255))>>8;
    }
    private static int[] offsets(int width,int size) {
        int[] o=new int[GRID*GRID];
        for(int y=0;y<GRID;y++) for(int x=0;x<GRID;x++)
            o[y*GRID+x]=((2*y+1)*size/(2*GRID))*width+(2*x+1)*size/(2*GRID);
        return o;
    }
    private static int diff(int a,int b) {
        return Math.abs(((a>>>16)&255)-((b>>>16)&255))
             + Math.abs(((a>>>8)&255)-((b>>>8)&255)) + Math.abs((a&255)-(b&255));
    }
    private static final int[] PROBE={12,15,18,32,35,38,52,55,58,72,75,78,91,94,97};
    private static final int MAX_ERROR=25*3*GRID*GRID;
    public static List<Hit> scan(Scene s,List<Template> templates) {
        List<Hit> candidates=new ArrayList<>();
        int cols=(s.width+15)/16, rows=(s.height+15)/16;
        for(Template t:templates) {
            Hit[] best=new Hit[cols*rows];
            int previousSize=-1;
            for(int scale:new int[]{85,100,115}) {
                int size=Math.max(MIN_SIZE,Math.min(MAX_SIZE,(t.size*scale+50)/100));
                if(size==previousSize) continue;
                previousSize=size;
                int[] offset=offsets(s.width,size);
                int half=size/2, maxX=s.width-size+half,maxY=s.height-size+half;
                for(int y=half;y<=maxY;y+=3) for(int x=half;x<=maxX;x+=3) {
                    if(!s.valid(x,y,size)) continue;
                    int base=(y-half)*s.width+x-half,err=0;
                    for(int i:PROBE) err+=diff(s.pixels[base+offset[i]],t.pixels[i]);
                    if(err>33*3*PROBE.length) continue;
                    err=0;
                    for(int i=0;i<offset.length;i++) {
                        err+=diff(s.pixels[base+offset[i]],t.pixels[i]);
                        if(err>MAX_ERROR) break;
                    }
                    if(err>MAX_ERROR) continue;
                    int score=100-(err*100/(255*3*GRID*GRID));
                    int cell=(y/16)*cols+x/16;
                    if(best[cell]==null||score>best[cell].similarity)
                        best[cell]=new Hit(t.label,x,y,size,score);
                }
            }
            for(Hit h:best) if(h!=null) candidates.add(h);
        }
        candidates.sort(Comparator.comparingInt((Hit hit)->hit.similarity).reversed());
        List<Hit> result=new ArrayList<>();
        for(Hit h:candidates) {
            boolean overlap=false, ambiguous=false;
            for(Hit top:result) {
                int radius=Math.max(h.size,top.size)*2/3;
                if(Math.abs(top.x-h.x)<radius && Math.abs(top.y-h.y)<radius) {overlap=true;break;}
            }
            if(overlap) continue;
            for(Hit other:candidates) {
                if(other.label==h.label || other.similarity<h.similarity-2) continue;
                if(Math.abs(other.x-h.x)<h.size/2 && Math.abs(other.y-h.y)<h.size/2) {ambiguous=true;break;}
            }
            if(!ambiguous) result.add(h);
            if(result.size()>=8) break;
        }
        return result;
    }
}
