package rs.ac.bg.etf.pp1;

import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.List;
import java.util.Stack;

import org.apache.log4j.Logger;

import rs.ac.bg.etf.pp1.ast.*;
import rs.etf.pp1.symboltable.*;
import rs.etf.pp1.symboltable.concepts.*;

public class SemAnalyzer extends VisitorAdaptor {
	private boolean errorDetected = false;
	Logger log = Logger.getLogger(getClass());
	private Obj currentProgram;
	private Struct currentType;
	private int constant;
	private Struct constantType;
	private Struct boolType = Tab.find("bool").getType();
	private Obj mainMethod;
	private Obj currentMethod;
	
	private Obj enumNode;
	private HashMap<Integer, String> enumVars = new HashMap<>();
	private Stack<List<Integer>> switchCase = new Stack<>();
	private boolean returnHappend = false;

	private int loopCnt = 0;
	private int switchLoop;
	private int paramCnt;
	int nVars;
	
	/*OBJASNJENJE find i findSymbol
	 * ako find simbol ne pronadje u tabeli globalno on vraca novi Obj 
	 * dok findSymbol vraca NULL */

	/* LOG MESSAGES */
	public void report_error(String message, SyntaxNode info) {
		errorDetected  = true;
		StringBuilder msg = new StringBuilder(message);
		int line = (info == null) ? 0: info.getLine();
		if (line != 0)
			msg.append (" na liniji ").append(line);
		log.error(msg.toString());
	}

	public void report_info(String message, SyntaxNode info) {
		StringBuilder msg = new StringBuilder(message); 
		int line = (info == null) ? 0: info.getLine();
		if (line != 0)
			msg.append (" na liniji ").append(line);
		log.info(msg.toString());
	}
	
	public boolean passed() {
		return !errorDetected;
	}

	private boolean isValidObj(Obj obj) {
		return obj != null && obj != Tab.noObj;
	}

	private boolean isBuiltInType(Struct type) {
		return type != null
				&& (type.equals(Tab.intType)
						|| type.equals(Tab.charType)
						|| type.equals(boolType));
	}

	private boolean isOneDimensionalBuiltInArray(Struct type) {
		return type != null
				&& type.getKind() == Struct.Array
				&& type.getElemType() != null
				&& type.getElemType().getKind() != Struct.Array
				&& isBuiltInType(type.getElemType());
	}
	

	/* SEMANTIC PASS CODE */

	@Override
	public void visit(ProgramName programName) {
		currentProgram = Tab.insert(Obj.Prog, programName.getI1(), Tab.noType);
		Tab.openScope();
	}
	@Override
	public void visit(Program program) {
		this.nVars = Tab.currentScope().getnVars(); // dohvatam broj glob promjenljivih koje su mi potrebne za generisanje koda 
		Tab.chainLocalSymbols(currentProgram);
		Tab.closeScope();
		currentProgram = null;
		if(mainMethod == null || mainMethod.getLevel() > 0) {
			report_error("Program nema adekvatnu main metodu", program);
		}

	}
	
	/* CONST DECLARATIONS */
	@Override
	public void visit(ConDecl conDecl) {
		Obj conObj = Tab.find(conDecl.getI1());
		if(conObj != Tab.noObj) {
			report_error("Dvostruka definicija konstante: " + conDecl.getI1(), conDecl);
		}
		else {
			if(constantType.assignableTo(currentType)) {
				conObj = Tab.insert(Obj.Con, conDecl.getI1(), currentType);
				conObj.setAdr(constant);
			}
			else {
				report_error("Neadekvatna dodela konstanti: " + conDecl.getI1(), conDecl);
			}
		}
	}
	
	@Override
	public void visit(Constant_n constant_n) {
		constant = constant_n.getN1();
		constantType = Tab.intType;
	}
	@Override
	public void visit(Constant_c constant_c) {
		constant = constant_c.getC1();
		constantType = Tab.charType;
	}
	@Override
	public void visit(Constant_b constant_b) {
		constant = constant_b.getB1();
		constantType = boolType;
	}
	public void visit(Type type) {
		Obj typeObj = Tab.find(type.getI1());
		if(typeObj == Tab.noObj) {
			report_error("Nepostojeci tip podatka: " + type.getI1(), type);
			type.struct = currentType = Tab.noType;
		}
		else if(typeObj.getKind() != Obj.Type) {
			report_error("Neadekvatan tip podatka: " + type.getI1(), type);
			type.struct = currentType = Tab.noType;
		}
		else
			type.struct = currentType = typeObj.getType();
	}
	/* VAR DECLARATIONS */
	@Override
	public void visit(VarDecl_var varDecl_var) {
		// find pretrazuje u cijloj tableli ne u scopeu u kojem hocu da trazim 
		//Obj varObj = Tab.find(varDecl_var.getI1());
		Obj varObj = null;
		if(currentMethod == null) {
			varObj = Tab.find(varDecl_var.getI1());
		}
		else {
			varObj = Tab.currentScope.findSymbol(varDecl_var.getI1());
		}
		
		// Ukoliko je varObj neki objekat dohvacen iz tabele ili je null 
		// buduci da ga je findSymbol dohvatio jer postoji
		if(varObj == Tab.noObj || varObj == null) {
			varObj = Tab.insert(Obj.Var, varDecl_var.getI1(), currentType);		}
		else {
			report_error("Dvostruka definicija varijable: " + varDecl_var.getI1(), varDecl_var);
		}
	}
	@Override
	public void visit(VarDecl_array varDecl_array) {
		Obj varObj = null;
		if(currentMethod == null) {
			varObj = Tab.find(varDecl_array.getI1());
		}
		else {
			varObj = Tab.currentScope.findSymbol(varDecl_array.getI1());
		} // pokusaj pronaci u tabeli
		if(varObj == Tab.noObj || varObj == null) {
			varObj = Tab.insert(Obj.Var, varDecl_array.getI1(), new Struct(Struct.Array, currentType));		}
		else {
			report_error("Dvostruka definicija varijable: " + varDecl_array.getI1(), varDecl_array);
		}
	}
	
	/*METHOD DECLARATIONS*/
	@Override
	public void visit(MethodName methodName) {
		methodName.obj = currentMethod = Tab.insert(Obj.Meth, methodName.getI2(), currentType); // ispravi za return koji nije void
		returnHappend = false;
		Tab.openScope();
		if( methodName.getI2().equalsIgnoreCase("main") && currentType == Tab.noType) {
			mainMethod = currentMethod;
		}
	}
	@Override	
	public void visit(MethodDecl methodDecl) {
		Tab.chainLocalSymbols(currentMethod);
		Tab.closeScope();
		if(currentMethod.getType() != Tab.noType && !returnHappend) {
			report_error("Ne postoji return unutar metoda " + currentMethod.getName(), methodDecl);
		}
		currentMethod = null;
		returnHappend = false;
		
	}
	@Override 
	public void visit(ReturnType_void returnType_void) {
		currentType = Tab.noType;
	}
	@Override
	public void visit(ReturnType_concrete rt) {
		rt.struct = currentType;
	}
	
	/*FORM PARS DECLARATIONS*/
	public void visit(FormParamUnit_var formParamUnit_var) {
		// find pretrazuje u cijloj tableli ne u scopeu u kojem hocu da trazim 
		//Obj varObj = Tab.find(varDecl_var.getI1());
		Obj varObj = null;
		if(currentMethod == null) {
			report_error("Semanticka greska. []", formParamUnit_var);
		}
		else {
			varObj = Tab.currentScope.findSymbol(formParamUnit_var.getI2());
		}
		
		// Ukoliko je varObj neki objekat dohvacen iz tabele ili je null 
		// buduci da ga je findSymbol dohvatio jer postoji
		if(varObj == Tab.noObj || varObj == null) {
			varObj = Tab.insert(Obj.Var, formParamUnit_var.getI2(), currentType);
			varObj.setFpPos(1);
			currentMethod.setLevel(currentMethod.getLevel()+1);
		}
		else {
			report_error("Dvostruka definicija formalnog parametra: " + formParamUnit_var.getI2(), formParamUnit_var);
		}
	}
	@Override
	public void visit(FormParamUnit_array formParamUnit_array) {
		Obj varObj = null;
		if(currentMethod == null) {
			report_error("Semanticka greska. []", formParamUnit_array);
		}
		else {
			varObj = Tab.currentScope.findSymbol(formParamUnit_array.getI2());
		} // pokusaj pronaci u tabeli
		if(varObj == Tab.noObj || varObj == null) {
			varObj = Tab.insert(Obj.Var, formParamUnit_array.getI2(), new Struct(Struct.Array, currentType));
			varObj.setFpPos(1);
			currentMethod.setLevel(currentMethod.getLevel()+1);
		}
		else {
			report_error("Dvostruka definicija varijable: " + formParamUnit_array.getI2(), formParamUnit_array);
		}
	}
	/*ENUM DECLARATIONS*/ 
	@Override
	public void visit(EnumDeclName enumDeclName) {
		Obj enumNode = Tab.find(enumDeclName.getI1()); // pokusaj me pronaci u tabeli 
		if(enumNode != Tab.noObj) {
			report_error("Dvostruka definicija enuma: " + enumDeclName.getI1(), enumDeclName);
		}
		else {
			
			Struct str = new Struct (Struct.Enum, Tab.intType);
			enumNode = Tab.insert(Obj.Type, enumDeclName.getI1(), str); // ako me nema onda me dodaj u type ime mi je enumDeclName a tip mi je enum 
			this.enumNode = enumNode;
			Tab.openScope();
		}
		
	}
	@Override
	public void visit(EnumDecl enumDecl) {
		Tab.chainLocalSymbols(enumNode);
		Tab.closeScope();
		enumVars.clear();
		enumNode = null;
		constant = 0;
	}
	

	@Override
	public void visit(EnumElem_assign enumElem_assign) {
		constant = enumElem_assign.getN2();
		if(Tab.currentScope.findSymbol(enumElem_assign.getI1())!= null || enumVars.get(constant) != null) { // pokusaj me pronaci u tabeli
			report_error("Dvostruka definicija enum konstante: " + enumElem_assign.getI1(), enumElem_assign);
		}else {
			Obj enumObj = Tab.insert(Obj.Con, enumElem_assign.getI1(), enumNode.getType());
			enumObj.setAdr(constant);
			enumVars.put(constant, enumElem_assign.getI1());
			constant = constant + 1;
		}
		
	}
	@Override
	public void visit(EnumElem_noAssign enumElem_noAssign) {
		if(Tab.currentScope.findSymbol(enumElem_noAssign.getI1())!= null || enumVars.get(constant) != null) { // pokusaj me pronaci u tabeli
			report_error("Dvostruka definicija enum konstante: " + enumElem_noAssign.getI1(), enumElem_noAssign);
		}else {
			Obj enumObj = Tab.insert(Obj.Con, enumElem_noAssign.getI1(), enumNode.getType());
			enumObj.setAdr(constant);
			enumVars.put(constant, enumElem_noAssign.getI1());
			constant = constant + 1;
		}
		
	}
	@Override
	public void visit(Designator_Ident designator) {
		var currentObj = Tab.find(designator.getI1()); // cijela tabela simbola se pretrazuje 
		if(currentObj == Tab.noObj) {
			report_error("Pristup nedefinisanoj varijabli " + designator.getI1(), designator );
			designator.obj = Tab.noObj;
		}
		else if(currentObj.getKind() != Obj.Con 
				&& currentObj.getKind() != Obj.Meth
				&& currentObj.getKind() != Obj.Var
				&& currentObj.getKind() != Obj.Elem
				) {
			report_error("Neadekvatna promjenljiva " + designator.getI1(), designator);
			designator.obj = Tab.noObj;
		}else {
			designator.obj = currentObj;
			switch(currentObj.getKind()) {
			case Obj.Con:
				report_info("Koriscena simbolicka konstanta " + currentObj.getName(), designator);
				break;
			case Obj.Var:
				if(currentObj.getLevel() == 0) {
					report_info("Koriscena globalna promjenljiva " + currentObj.getName(), designator);
				}else if(currentObj.getFpPos() == 1) {
					report_info("Koristen formalni parametar " + currentObj.getName(), designator);
				}else {
					report_info("Koriscena lokalna promjenljiva " + currentObj.getName(), designator);
				}
				break;
			case Obj.Meth:
				report_info("Koristen poziv globalne funkcije " + currentObj.getName(), designator);
				break;
			
		}}
	}

	@Override
	public void visit(DesignatorArrayName designatorArrayName) {
		Obj arrObj = Tab.find(designatorArrayName.getI1());
		if(arrObj == Tab.noObj) {
			designatorArrayName.obj = Tab.noObj;
		}else if(arrObj.getKind() != Obj.Var
			|| arrObj.getType().getKind() != Struct.Array
			) {
		report_error("Neadekvatna promjenljiva " + designatorArrayName.getI1(), designatorArrayName);
		designatorArrayName.obj = Tab.noObj;
		}else {
		designatorArrayName.obj = arrObj;
		}	
	}
	@Override
	public void visit(Designator_ArrayAccess designator) {
		Obj currentObj = designator.getDesignatorArrayName().obj;	
		var exprStruct = designator.getExpr().struct;
		
		if (currentObj == Tab.noObj) {
			designator.obj = Tab.noObj;
		}
		else if (!exprStruct.equals(Tab.intType) && exprStruct.getKind() != Struct.Enum){
			report_error("Indeksiranje se vrsi za cijelim brojem", designator);
			designator.obj = Tab.noObj;
		} else {
			designator.obj = new Obj(Obj.Elem, currentObj.getName() + "[$]", currentObj.getType().getElemType());
			report_info("Pristup elementu niza " + designator.getDesignatorArrayName().obj.getName() + "[Kind:" + designator.obj.getKind()+"]", designator);
		}
	}

	@Override
	public void visit(MapIterator mapIterator) {
		Obj iteratorObj = Tab.find(mapIterator.getI1());
		if(iteratorObj == Tab.noObj || iteratorObj.getKind() != Obj.Var) {
			report_error("Map identifikator mora biti deklarisana lokalna ili globalna promjenljiva: "
					+ mapIterator.getI1(), mapIterator);
			mapIterator.obj = Tab.noObj;
		} else {
			mapIterator.obj = iteratorObj;
		}
	}
	
	/*FACTORs -----------------*/
	@Override
	public void visit(Designator_Dot designator) {
		Obj currentObj = designator.getDesignatorAccessFieldName().obj;
		var currentAccessField = designator.getAccessModifierName();
		if(currentObj == Tab.noObj) {
			designator.obj = Tab.noObj;
			return;
		}
		if(currentAccessField instanceof Enum_Access) {
				
			var currentAccessFieldName = ((Enum_Access)designator.getAccessModifierName()).getI1();
			
			if(currentObj.getType().getKind() != Struct.Enum) {
				report_error("Nemoguc pristup", designator );
				designator.obj = Tab.noObj;
			}
			else {
				Collection<Obj> enumVars = currentObj.getLocalSymbols();
				Boolean found = false;
				for(Obj node : enumVars) {
					if(node.getName().equals(currentAccessFieldName)) {
						found = true;
						report_info("nasla sam " + currentAccessFieldName, designator);
						designator.obj = node;
						break;
					}
		
				}
				if (!found) {
					report_error("Pristup nedefinisanom enum clanu " + currentAccessFieldName, designator);
					designator.obj = Tab.noObj;
				}
			}
		}else if(currentAccessField instanceof Len_Access) {
			if(currentObj.getType().getKind() != Struct.Array) {
				designator.obj = Tab.noObj;
				report_error("Nemoguce izvrsiti metodu length nad ovim tipom podataka", designator);
			} else {
				Obj lenObj = new Obj(Obj.Var, currentObj.getName() +".length",Tab.intType);
				designator.obj = lenObj;
				report_info("Pristup duzini niza " + lenObj.getName(), designator);
			}
		}
	}
	@Override
	public void visit(DesignatorAccessFieldName designator) {
		Obj currentObj = Tab.find(designator.getI1());
		if(currentObj == Tab.noObj) {
			report_error("Pristup nedefinisanom simbolu " + designator.getI1(), designator);
			designator.obj = Tab.noObj;
		} else {
			designator.obj = currentObj;
		}
	}

	@Override
	public void visit(Factor_Num numFactor) {
		numFactor.struct = Tab.intType;
	}
	@Override
	public void visit(Factor_Char charFactor) {
		charFactor.struct = Tab.charType;
	}
	
	@Override
	public void visit(Factor_Bool boolFactor) {
		boolFactor.struct = boolType;
	}
	
	@Override
	public void visit(Factor_Designator factor) {
		
		factor.struct = factor.getDesignator().obj.getType();
	}
	
	@Override
	public void visit(Factor_Expr factor) {
		factor.struct = factor.getExpr().struct;
	}
	
	@Override
	public void visit(Factor_NewArray factor) {
		if(currentType == null) {
			factor.struct = Tab.noType;
		} else if (!factor.getExpr().struct.equals(Tab.intType)){
			report_error("Pristup clanu nenumerickom vrijednoscu.", factor);
			factor.struct = Tab.noType;
		} else {
			factor.struct = new Struct(Struct.Array, currentType);
		}
	}
	
	
	@Override 
	public void visit(Factor_FuncCall factor) {
		if(factor.getDesignator().obj.getKind() != Obj.Meth) {
			report_error("Poziv neadekvatne metode: " + factor.getDesignator().obj.getName(), factor);
			factor.struct = Tab.noType;
		}
		else {
			factor.struct = factor.getDesignator().obj.getType();
	        List<Struct> fpList = new ArrayList<>();
	        
	        // STANDARD FIX: First N locals are the formal parameters (where N = level)
	        int paramCount = 0;
	        for(Obj local: factor.getDesignator().obj.getLocalSymbols()) {
	            if(paramCount < factor.getDesignator().obj.getLevel()) {
	                fpList.add(local.getType());
	                paramCount++;
	            } else {
	                break; // No need to check the rest of the local variables
	            }
	        }
			ActParCounter apc = new ActParCounter();
			factor.getActPars().traverseBottomUp(apc);
			List<Struct> apList = apc.finalActParList;
			try {
				if(fpList.size() != apList.size()) {
					throw new Exception("Broj prosljedjenih parametara");
				}
				for( int i=0 ; i < fpList.size(); i++) {
					Struct fps = fpList.get(i);
					Struct aps = apList.get(i);
					if(!fps.assignableTo(aps)) {
						throw new Exception("Pogresno proslijedjen tip");
					}
				}
			}catch(Exception e) {
				report_error("["+e.getMessage()+"] Nekompatibilnost parametara pri pozivu metode "+ factor.getDesignator().obj.getName(), factor);
			}
		}
			
			
	}

	
	// expr
	
	@Override
	public void visit(MulopFactorList_factor factor) {
		factor.struct = factor.getFactor().struct;
	}
	
	@Override
	public void visit(MulopFactorList_mul factor) {
		Struct left = factor.getMulopFactorList().struct;
		Struct right = factor.getFactor().struct;
		
		if((left.equals(Tab.intType) || left.getKind() == Struct.Enum) && (right.equals(Tab.intType) || right.getKind() == Struct.Enum)) {
			factor.struct= Tab.intType;
		}else {
			report_error("mulop operacija ne int vrijednosti ", factor);
			factor.struct = Tab.noType;
		}
	}
	
	@Override
	public void visit(Term term) {
		term.struct = term.getMulopFactorList().struct;
	}
	@Override
	public void visit(AddopTermList_term term) {
		term.struct = term.getTerm().struct;
	}

	@Override
	public void visit(AddopTermListSub_term term) {
		Struct operandType = term.getTerm().struct;
		if(operandType.equals(Tab.intType)) {
			term.struct = Tab.intType;
		} else {
			report_error("Operator - se moze primijeniti samo na vrijednost tipa int", term);
			term.struct = Tab.noType;
		}
	}
	
	@Override
	public void visit(AddopTermList_add term) {
		Struct left = term.getAddopTermList().struct;
		Struct right = term.getTerm().struct;
		
		if((left.equals(Tab.intType)|| left.getKind() == Struct.Enum) && (right.equals(Tab.intType) || right.getKind() == Struct.Enum)) {
			term.struct= Tab.intType;
		}else {
			report_error("addop operacija ne int vrijednosti ", term);
			term.struct = Tab.noType;
		}
	}
	@Override
	public void visit(ExprNonTern expr) {
		expr.struct = expr.getAddopTermList().struct;
	}
	@Override
	public void visit(Expr_NonTern expr) {
		expr.struct = expr.getExprNonTern().struct;
	}
	
	@Override // vrati se na ovo kad uradis conditione
	public void visit(ExprTern expr) {
		var trueExpr= expr.getExpr().struct;
		var falseExpr = expr.getExpr1().struct;
		
		if(!trueExpr.compatibleWith(falseExpr)) {
			report_error("Operatori u ternarnom isprazu moraju da budu kompatibilni tipovi", expr);
			expr.struct = Tab.noType;
		}else if(trueExpr.equals(falseExpr)) {
			expr.struct = trueExpr;
		}else {
			expr.struct = trueExpr.equals(Tab.nullType) ? falseExpr : trueExpr;
		}
	}
	
	@Override
	public void visit(Expr_Tern expr) {
		expr.struct = expr.getExprTern().struct;
	}
	
	/*Designator Statements*/
	
	
	
	@Override
	public void visit(DesignatorStatement_assign statement) {
		var kind = statement.getDesignator().obj.getKind();
		Struct exprType = statement.getExpr().struct;
		Struct destType = statement.getDesignator().obj.getType();
		if(kind != Obj.Var && kind != Obj.Elem) {
			report_error("Dodjela u neadekvatnu promjenljivun" +statement.getDesignator().obj.getName(), statement);
		}else 	if (
			    !exprType.assignableTo(destType) &&
			    !(exprType.getKind() == Struct.Enum && destType.equals(Tab.intType))
			) {
			    report_error("Neadekvatna dodjela vrijednosti u promjenljivu " 
			        + statement.getDesignator().obj.getName(), statement);
			}
	}


	@Override
	public void visit(DesignatorStatement_findAny statement) {
		Obj destination = statement.getDesignator().obj;
		Obj source = statement.getDesignatorAccessFieldName().obj;
		Struct expressionType = statement.getExpr().struct;

		if(!isValidObj(destination) || !isValidObj(source)) {
			return;
		}

		if(destination.getKind() != Obj.Var || !destination.getType().equals(boolType)) {
			report_error("Lijevi designator operacije findAny mora biti promjenljiva tipa bool", statement);
		}

		if(!isOneDimensionalBuiltInArray(source.getType())) {
			report_error("Desni designator operacije findAny mora biti jednodimenzionalni niz ugradjenog tipa", statement);
			return;
		}

		Struct elementType = source.getType().getElemType();
		if(!expressionType.equals(elementType)) {
			report_error("Tip izraza u findAny mora biti isti kao tip elemenata niza", statement);
		}
	}

	@Override
	public void visit(DesignatorStatement_map statement) {
		Obj destination = statement.getDesignator().obj;
		Obj source = statement.getDesignatorAccessFieldName().obj;
		Obj iterator = statement.getMapIterator().obj;
		Struct expressionType = statement.getExpr().struct;

		if(!isValidObj(destination) || !isValidObj(source)) {
			return;
		}

		boolean destinationIsValidArray = isOneDimensionalBuiltInArray(destination.getType());
		if(destination.getKind() != Obj.Var || !destinationIsValidArray) {
			report_error("Lijevi designator operacije map mora biti prethodno deklarisan jednodimenzionalni niz ugradjenog tipa", statement);
		}

		boolean sourceIsValidArray = isOneDimensionalBuiltInArray(source.getType());
		if(!sourceIsValidArray) {
			report_error("Desni designator operacije map mora biti jednodimenzionalni niz ugradjenog tipa", statement);
			return;
		}

		Struct sourceElementType = source.getType().getElemType();
		if(isValidObj(iterator) && !iterator.getType().equals(sourceElementType)) {
			report_error("Map identifikator mora biti istog tipa kao elementi izvornog niza", statement);
		}

		if(!isBuiltInType(expressionType)) {
			report_error("Izraz operacije map na nivou B mora imati ugradjeni tip", statement);
		} else if(destinationIsValidArray
				&& !destination.getType().getElemType().equals(expressionType)) {
			report_error("Tip izraza operacije map mora odgovarati tipu elemenata odredisnog niza", statement);
		}
	}
	public void visit(DesignatorStatement_inc statement) {
		var type = statement.getDesignator().obj.getType();
		var kind = statement.getDesignator().obj.getKind();
		if(!type.equals(Tab.intType) ) {
			report_error("Neodgovarjajuci tip promjenljive za inc" + statement.getDesignator().obj.getName() +statement.getDesignator().obj.getName(), statement);
		}else if (kind != Obj.Var && kind != Obj.Elem){
			report_error("Dodjela u neadekvatnu promjenljivu" +statement.getDesignator().obj.getName(), statement);
		}
	}
	public void visit(DesignatorStatement_dec statement) {
		var type = statement.getDesignator().obj.getType();
		var kind = statement.getDesignator().obj.getKind();
		if(!type.equals(Tab.intType) ) {
			report_error("Neodgovarjajuci tip promjenljive za dec" + statement.getDesignator().obj.getName() +statement.getDesignator().obj.getName(), statement);
		}else if (kind != Obj.Var && kind != Obj.Elem){
			report_error("Dodjela u neadekvatnu promjenljivu" +statement.getDesignator().obj.getName(), statement);
		}
	}
	
	@Override
	public void visit(DesignatorStatement_ActPars statement) {
		if(statement.getDesignator().obj.getKind() != Obj.Meth) {
			report_error("Poziv neadekvatne metode " + statement.getDesignator().obj.getName(), statement);
		}
		else {
			List<Struct> fpList = new ArrayList<>();
			int paramCount = 0;
			for(Obj local: statement.getDesignator().obj.getLocalSymbols()) {
				if(paramCount < statement.getDesignator().obj.getLevel()) {
					fpList.add(local.getType());
					paramCount++;
				}else {
					break;
				}
			}
			ActParCounter apc = new ActParCounter();
			statement.getActPars().traverseBottomUp(apc);
			List<Struct> apList = apc.finalActParList;
			try {
				if(fpList.size() != apList.size()) {
					throw new Exception("Broj prosljedjenih parametara");
				}
				for( int i=0 ; i < fpList.size(); i++) {
					Struct fps = fpList.get(i);
					Struct aps = apList.get(i);
					if(!fps.assignableTo(aps)) {
						throw new Exception("Pogresno proslijedjen tip");
					}
				}
			}catch(Exception e) {
				report_error("["+e.getMessage()+"] Nekompatibilnost parametara pri pozivu metode "+ statement.getDesignator().obj.getName(), statement);
			}
		}
		
	}
	
	
	
	public void visit(Statement_read statement) {
		var type = statement.getDesignator().obj.getType();
		var kind = statement.getDesignator().obj.getKind();
		if(kind != Obj.Var && kind != Obj.Elem ){
			report_error("Dodjela u neadekvatnu promjenljivu" +statement.getDesignator().obj.getName(), statement);
		}else if (!type.equals(Tab.intType) && !type.equals(Tab.charType) && !type.equals(boolType) ){
			report_error("Neodgovarjajuci tip promjenljive" + statement.getDesignator().obj.getName() +statement.getDesignator().obj.getName(), statement);
		}
	}
	
	public void visit(Statement_printExpr statement) {
		var type = statement.getExpr().struct;
		if (!type.equals(Tab.intType) && !type.equals(Tab.charType) && !type.equals(boolType) ){
			report_error("Neodgovarjajuci tip promjenljive za print", statement);
		}
	}
	public void visit(Statement_printExprWithNum statement) {
		var type = statement.getExpr().struct;
		if (!type.equals(Tab.intType) && !type.equals(Tab.charType) && !type.equals(boolType) ){
			report_error("Neodgovarjajuci tip promjenljive za print", statement);
		}
	}
	@Override
	public void visit(Statement_returnExpr statement) {
		returnHappend = true;
		if(!currentMethod.getType().equals(statement.getExpr().struct)) {
			report_error("Dogodio se navalidan return iskaz unutar metode:"+ currentMethod.getName(), statement);
		}
	}
	@Override
	public void visit(Statement_returnVoid statement) {
		returnHappend = true;
		if(currentMethod.getType() != Tab.noType) {
			report_error("Dogodio se navalidan return iskaz unutar metode:"+ currentMethod.getName(), statement);
		}
	}

	@Override
	public void visit(Statement_break statement) {
		if(loopCnt == 0 && switchLoop ==0) {
			report_error("Break se koristi samo unutar petlji i switcheva", statement);
		}
	}
	@Override
	public void visit(Statement_continue statement) {
		if(loopCnt == 0) {
			report_error("Continue se koristi samo unutar petlji", statement);
		}
	}
	@Override 
	public void visit(Statement_switch statement) {
		if(statement.getExpr().struct != Tab.intType) { // da li ovdje treba dodati enum
			report_error("Neodgovarajuci tip u switchu", statement);
		}
		switchCase.pop();
		switchLoop--;
	}
	@Override 
	public void visit(StatementSwitchCaseList_rec statement) {
		if(!switchCase.peek().contains(statement.getN2())){
			switchCase.peek().add(statement.getN2());
		} else {
			report_error("Ovaj case vec postoji",statement);
		}
	}
	@Override
	public void visit(SwitchToken caseBegin) {
		switchCase.push(new ArrayList<>());
		switchLoop ++;
	}
	
	public void visit(Statement_for statement) {
		loopCnt--;
	}
	
	@Override
	public void visit(ForPostStatement_Epsilon forPostStatement) {
		loopCnt++;
	}
	
	@Override
	public void visit(ForPostStatement_DesignatorStatement forPostStatement) {
		loopCnt++;
	}
	
	
	
	/*Conditions*/
	@Override
	public void visit(CondFact_e condFact) {
		if(!condFact.getExprNonTern().struct.equals(boolType)) {
			report_error("Logicki operand nije tipa bool.", condFact);
			condFact.struct = Tab.noType;
		} else {
			condFact.struct = boolType;
		}
	}
	@Override
	public void visit(CondFact_add condFact) {
		var left = condFact.getExprNonTern().struct;
		var right = condFact.getExprNonTern1().struct;
		if( left.compatibleWith(right) ) {
			if(left.isRefType() || right.isRefType()) {
				if(condFact.getRelop() instanceof Relop_eq || condFact.getRelop() instanceof Relop_neq ) {
					condFact.struct = boolType;
				} 
				else {
					report_error("Poredjenje sa neadekavtnim relacionim operatorom.", condFact);
					condFact.struct = Tab.noType;
				}
			}else {
				condFact.struct = boolType;
			}
			
		} else {
			report_error("Operandi nisu kompatibilni.", condFact);
			condFact.struct = Tab.noType;
		}
	}
	@Override
	public void visit(CondFactList_e condFact) {
		if(!condFact.getCondFact().struct.equals(boolType)) {
			report_error("Logicki operand nije tipa bool.", condFact);
			condFact.struct = Tab.noType;
		} else {
			condFact.struct = boolType;
		}
	}
	@Override
	public void visit(CondFactList_rec condFact) {
		if(condFact.getCondFact().struct.equals(boolType) && condFact.getCondFactList().struct.equals(boolType) ) {
			condFact.struct = boolType;
		} else {
			report_error(" AND Operandi nisu tipa bool.", condFact);
			condFact.struct = Tab.noType;
		}
	}
	@Override
	public void visit(CondTerm condTerm) {
		condTerm.struct = condTerm.getCondFactList().struct;
	}
	@Override
	public void visit(CondTermList_e condFact) {
		if(!condFact.getCondTerm().struct.equals(boolType)) {
			report_error("Logicki operand nije tipa bool.", condFact);
			condFact.struct = Tab.noType;
		} else {
			condFact.struct = boolType;
		}
	}
	@Override
	public void visit(CondTermList_rec condFact) {
		if(condFact.getCondTerm().struct.equals(boolType) && condFact.getCondTermList().struct.equals(boolType) ) {
			condFact.struct = boolType;
		} else {
			report_error(" OR Operandi nisu tipa bool.", condFact);
			condFact.struct = Tab.noType;
		}
	}
	@Override
	public void visit(Condition condition) {
		condition.struct = condition.getCondTermList().struct;
		if(!condition.struct.equals(boolType)) {
			report_error("uslov nije tipa bool", condition);
		}
	}
	
	

	
}