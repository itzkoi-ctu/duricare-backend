package ctu.project.DuriCare.knowledge.governance;
import org.springframework.boot.autoconfigure.AutoConfigurationImportFilter;
import org.springframework.boot.autoconfigure.AutoConfigurationMetadata;
/** Publication owns its explicit SDK/native adapters; no baseline AI initializer. */
public final class LiveAutoConfigurationFilter implements AutoConfigurationImportFilter {
    public boolean[] match(String[] names,AutoConfigurationMetadata metadata){
        boolean[] result=new boolean[names.length];
        for(int i=0;i<names.length;i++)result[i]=names[i]==null||!names[i].startsWith("org.springframework.ai.");
        return result;
    }
}
