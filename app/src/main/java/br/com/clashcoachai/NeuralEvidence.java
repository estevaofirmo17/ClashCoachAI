package br.com.clashcoachai;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

/** Merge two views of the same instant, without promoting a weaker class from the deck. */
public final class NeuralEvidence {
    private NeuralEvidence(){}
    public static final class Candidate {
        public final NeuralBoxes.Hit hit;
        public final boolean agreement, ambiguous;
        Candidate(NeuralBoxes.Hit h, boolean a, boolean b){hit=h;agreement=a;ambiguous=b;}
        public boolean named(boolean permitted, int sightings) {
            return permitted && !ambiguous && (hit.score>=.75f ||
                (agreement && hit.score>=.48f) || (sightings>=2 && hit.score>=.55f));
        }
    }
    public static List<Candidate> combine(List<NeuralBoxes.Hit> full,List<NeuralBoxes.Hit> zoom) {
        List<NeuralBoxes.Hit> all=new ArrayList<>(full); all.addAll(zoom);
        all.sort(Comparator.comparingDouble((NeuralBoxes.Hit h)->h.score).reversed());
        List<Candidate> out=new ArrayList<>();
        for(NeuralBoxes.Hit h:all) {
            if(out.stream().anyMatch(c->NeuralBoxes.iou(c.hit,h)>.55f))continue;
            List<NeuralBoxes.Hit> opposite=full.contains(h)?zoom:full;
            boolean agrees=opposite.stream().anyMatch(k->k.label==h.label && k.score>=.32f &&
                NeuralBoxes.iou(k,h)>.30f);
            boolean conflict=all.stream().anyMatch(k->k.label!=h.label && k.score>=.35f &&
                h.score-k.score<.20f && NeuralBoxes.iou(k,h)>.50f);
            out.add(new Candidate(h,agrees,conflict));
            if(out.size()>=30)break;
        }
        return out;
    }
}
