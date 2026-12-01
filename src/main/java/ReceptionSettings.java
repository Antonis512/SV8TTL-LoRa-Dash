package org.overmesh.android;

/** Current radio settings describe only receptions during their known interval. */
final class ReceptionSettings {
    static String observed(String label,int generation,int settingsGeneration,long since,long received,long now){
        return generation==settingsGeneration&&since>0&&received>=since&&received<=now?label:"";
    }
}
