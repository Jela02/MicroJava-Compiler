package rs.ac.bg.etf.pp1;


import java.io.BufferedReader;
import java.io.File;
import java.io.FileOutputStream;
import java.io.FileReader;
import java.io.Reader;

import org.apache.log4j.Logger;
import org.apache.log4j.xml.DOMConfigurator;

import java_cup.runtime.Symbol;
import rs.ac.bg.etf.pp1.ast.*;
import rs.ac.bg.etf.pp1.util.Log4JUtils;
import rs.etf.pp1.mj.runtime.Code;
import rs.etf.pp1.symboltable.*;
import rs.etf.pp1.symboltable.concepts.Obj;
import rs.etf.pp1.symboltable.concepts.Struct;

public class Compiler {
	static {
		DOMConfigurator.configure(Log4JUtils.instance().findLoggerConfigFile());
		Log4JUtils.instance().prepareLogFile(Logger.getRootLogger());
	}
	
	public static void main(String[] args) throws Exception{
		Logger log = Logger.getLogger(Compiler.class);
		Reader br = null;
		
		try {
			// pravi se novi fajl nad ovim 
			File sourceCode = new File("test/program.mj");
			log.info("Compiling source file: " + sourceCode.getAbsolutePath());
			// hoce da cita fajl bajt po pajt zato imam buffered reader 
			br = new BufferedReader(new FileReader(sourceCode));
			Yylex lexer = new Yylex(br);
			
			// objekat parsera iz leksera uzima token po token pokusava ga uklopitiu gramatiku i formira AST stablo 
			MJParser p = new MJParser(lexer);
			Symbol s = p.parse();
			// u ovo s.value je adresa korijena naseg stabla
			Program prog = (Program)(s.value);
			
			//ispis AST stabla 
			log.info(prog.toString(""));
			log.info("================================================");
			
			// Inicijalizacija tabele simbola
			Tab.init();
			Struct boolType = new Struct(Struct.Bool);
			Obj boolObj = Tab.insert(Obj.Type, "bool", boolType);
			boolObj.setAdr(-1);
			boolObj.setLevel(-1);
			
			// Semanticka analiza 
			SemAnalyzer sa = new SemAnalyzer();
			prog.traverseBottomUp(sa);
			
			// Ispit tabele simbola
			log.info("================================================");
			Tab.dump();
			
		
				if(!p.errorDetected && sa.passed()) {
					//generisanje koda 
					File objFile = new File("test/program.obj");
					if(objFile.exists())objFile.delete();
					CodeGenerator cg = new CodeGenerator();
					prog.traverseBottomUp(cg);
					Code.dataSize = sa.nVars;
					Code.mainPc = cg.getMainPc();
					Code.write(new FileOutputStream(objFile));
					log.info("Generisanje uspesno zavrseno!");
				}else {
					log.error("Parsiranje NIJE uspesno zavrseno!");
				}
	
		} catch (Exception e) {
			// TODO: handle exception
		}
	}
}
