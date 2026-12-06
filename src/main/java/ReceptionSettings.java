package org.overmesh.android;

/** Current radio settings describe only receptions during their known interval. */
final class ReceptionSettings {
    /** Undated signal samples are explicitly recorded at phone receipt time, unlike node database history. */
    static String signalObserved(String label,int generation,int settingsGeneration,long since,long received,long phoneReceipt){
        return observed(label,generation,settingsGeneration,since,received>0?received:phoneReceipt,phoneReceipt);
    }
    static String observed(String label,int generation,int settingsGeneration,long since,long received,long now){
        return generation==settingsGeneration&&since>0&&received>=since&&received<=now?label:"";
    }
}
