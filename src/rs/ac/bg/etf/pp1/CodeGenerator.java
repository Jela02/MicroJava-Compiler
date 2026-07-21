package rs.ac.bg.etf.pp1;

import java.util.LinkedList;
import java.util.Stack;

import rs.ac.bg.etf.pp1.ast.*;
import rs.etf.pp1.mj.runtime.Code;
import rs.etf.pp1.symboltable.Tab;
import rs.etf.pp1.symboltable.concepts.Obj;
import rs.etf.pp1.symboltable.concepts.Struct;

public class CodeGenerator extends VisitorAdaptor 
{
	private int mainPC;
	private Stack<Integer> skipCondFact = new Stack<>();
	private Stack<Integer> skipCondition = new Stack<>();
	private Stack<Integer> forAddrStack = new Stack<>();
	private Stack<Integer> elseJumpStack = new Stack<>();
	private int skipThen;
	private int skipElse;
	private int skipColon;
	private int forConditionStartAddr;
	private int endFor;

	/* Stanje koje koriste samo novi map AST cvorovi. */
	private final Stack<Integer> mapLoopStartStack = new Stack<>();
	private final Stack<Integer> mapExitJumpStack = new Stack<>();
	
	public CodeGenerator() {
		generateOrdMethod();
	}
	private static void	generateOrdMethod() {
		Obj ordObj = Tab.find("ord");
		ordObj.setAdr(Code.pc);
		Code.put(Code.enter);
		Code.put(1);
		Code.put(1);
		Code.put(Code.load_n);
		Code.put(Code.exit);
		Code.put(Code.return_);
	}
	/*private static void generatePreDefinedMethods() {
		generateOrdMethod();
	}*/
	public int getMainPc() {
		return this.mainPC;
	}
	private int returnRelop(Relop relop) {
		if(relop instanceof Relop_eq) {
			return Code.eq;
		}else if(relop instanceof Relop_neq) {
			return Code.ne;
		}else if(relop instanceof Relop_gt) {
			return Code.gt;
		}else if(relop instanceof Relop_gte) {
			return Code.ge;
		}else if(relop instanceof Relop_lt) {
			return Code.lt;
		}else if(relop instanceof Relop_lte) {
			return Code.le;
		}else return 0;
	}


	private void emitMapFindArrayLoad(Struct elementType) {
		Code.put(elementType.equals(Tab.charType) ? Code.baload : Code.aload);
	}

	private void emitMapFindArrayStore(Struct elementType) {
		Code.put(elementType.equals(Tab.charType) ? Code.bastore : Code.astore);
	}

	@Override
	public void visit(MethodName name) {
		name.obj.setAdr(Code.pc);//bitno da se ovo uradi prije enter instrukcije, pocetna adresa metode
		if(name.getI2().equalsIgnoreCase("main"))
			mainPC = Code.pc; // ovo je bitno za b fazu
		Code.put(Code.enter);
		Code.put(name.obj.getLevel()); //b1
		Code.put(name.obj.getLocalSymbols().size());//b2
	}
	@Override 
	public void visit(MethodDecl decl) {
		Code.put(Code.exit);
		Code.put(Code.return_);
	}
	
	@Override 
	public void visit(Statement_printExpr stmt) {
		Code.loadConst(0);
		if (stmt.getExpr().struct.equals(Tab.charType)) {
			Code.put(Code.bprint); // print zahtjeva val, width vrijednosti na steku 
		}else {
			Code.put(Code.print);
		}
	}
	@Override 
	public void visit(Statement_printExprWithNum stmt) {
		Code.loadConst(stmt.getN2());
		if (stmt.getExpr().struct.equals(Tab.charType)) {
			Code.put(Code.bprint); // print zahtjeva val, width vrijednosti na steku 
		}else {
			Code.put(Code.print);
		}
	}
	@Override 
	public void visit(Statement_returnVoid stmt) {
		Code.put(Code.exit);
		Code.put(Code.return_);
	}
	@Override 
	public void visit(Statement_returnExpr stmt) {
		Code.put(Code.exit);
		Code.put(Code.return_);
	}
	@Override 
	public void visit(Statement_read stmt) {
		if (stmt.getDesignator().obj.getType().equals(Tab.charType))
			Code.put(Code.bread);
		else
			Code.put(Code.read);
		Code.store(stmt.getDesignator().obj);
	}
	@Override
	public void visit(Statement_if stmt) {
		Code.fixup(elseJumpStack.pop());
	}
	@Override
	public void visit(Statement_ifElse stmt) {
		//netacne 
		Code.fixup(elseJumpStack.pop());
		//netacne + tacne 
		
	}

	// gdje god se desi expr, ta vrijenost ide na stek kada se vizituje 
	@Override
	public void visit(Factor_Num fact) {
		Code.loadConst(fact.getN1()); // ucitaj konstantu gura konstantu na stek 
	}
	@Override
	public void visit(Factor_Char fact) {
		Code.loadConst(fact.getC1());
	}
	@Override
	public void visit(Factor_Bool fact) {
		Code.loadConst(fact.getB1());
	}
	@Override
	public void visit(Factor_Designator fact) {
		if (!(fact.getDesignator() instanceof Designator_Dot)) Code.load(fact.getDesignator().obj);
	}

	@Override 
	public void visit(Factor_NewArray factor) {
		Code.put(Code.newarray);
		if(factor.getType().struct.equals(Tab.charType)) {
			Code.put(0);
		}else {
			Code.put(1);
		}
	}
	@Override
	public void visit(Factor_FuncCall factor) {
		int offset = factor.getDesignator().obj.getAdr() - Code.pc; // prije Code.call jer ce Code.put uvecati pc i skocilo bi se na prvi operand
		Code.put(Code.call);
		Code.put2(offset);
	}
	
	@Override
	public void visit(DesignatorAccessFieldName designator) {
		if(designator.obj.getType().getKind() == Struct.Array) Code.load(designator.obj);
	}
	@Override
	public void visit(DesignatorArrayName designator) {
		Code.load(designator.obj);
	}
	@Override
	public void visit(Designator_Dot designator) {// vrati se na ovo 
		if(designator.getAccessModifierName() instanceof Len_Access) Code.put(Code.arraylength);
		else Code.load(designator.obj);
	}

	@Override
	public void visit(DesignatorStatement_assign ds) {
		Code.store(ds.getDesignator().obj);
	}



	@Override
	public void visit(DesignatorStatement_findAny statement) {
		Obj destination = statement.getDesignator().obj;
		Struct elementType = statement.getDesignatorAccessFieldName().obj
				.getType().getElemType();

		/*
		 * Poslije obilaska djece stek je:
		 *     sourceArray, Expr
		 *
		 * Lijeva bool promjenljiva privremeno cuva vrijednost izraza.
		 * Na steku kroz petlju ostaju sourceArray i index.
		 */
		Code.store(destination);      // stek: sourceArray
		Code.loadConst(0);            // stek: sourceArray, index

		int loopStart = Code.pc;

		/*
		 * Provjera index < sourceArray.length uz cuvanje sourceArray/index.
		 * Prije skoka stek je sourceArray, index, length.
		 */
		Code.put(Code.dup2);          // source, index, source, index
		Code.put(Code.pop);           // source, index, source
		Code.put(Code.arraylength);   // source, index, length
		Code.put(Code.dup2);          // source, index, length, index, length
		Code.putFalseJump(Code.lt, 0);
		int notFoundJump = Code.pc - 2;

		Code.put(Code.pop);           // izbaci sacuvani length

		// sourceArray[index]
		Code.put(Code.dup2);
		emitMapFindArrayLoad(elementType);

		// sourceArray[index] == Expr
		Code.load(destination);
		Code.putFalseJump(Code.eq, 0);
		int nextElementJump = Code.pc - 2;

		Code.loadConst(1);
		Code.store(destination);
		Code.put(Code.pop);           // index
		Code.put(Code.pop);           // sourceArray
		Code.putJump(0);
		int endJump = Code.pc - 2;

		Code.fixup(nextElementJump);
		Code.loadConst(1);
		Code.put(Code.add);           // index++
		Code.putJump(loopStart);

		/* Kod neuslovljenog izlaska stek je sourceArray, index, length. */
		Code.fixup(notFoundJump);
		Code.put(Code.pop);           // length
		Code.put(Code.pop);           // index
		Code.put(Code.pop);           // sourceArray
		Code.loadConst(0);
		Code.store(destination);

		Code.fixup(endJump);
	}

	@Override
	public void visit(MapIterator mapIterator) {
		DesignatorStatement_map statement =
				(DesignatorStatement_map) mapIterator.getParent();
		Struct sourceElementType = statement.getDesignatorAccessFieldName().obj
				.getType().getElemType();
		Struct destinationElementType = statement.getDesignator().obj
				.getType().getElemType();

		/*
		 * DesignatorAccessFieldName je ostavio sourceArray na steku.
		 * Iterator se samo tokom inicijalizacije koristi za cuvanje reference.
		 */
		Code.store(mapIterator.obj);

		/*
		 * Pomocni heap okvir je int[3]:
		 *   frame[0] = sourceArray
		 *   frame[1] = destinationArray
		 *   frame[2] = index
		 *
		 * Referenca frame-a ostaje na steku tokom cijele map petlje.
		 */
		Code.loadConst(3);
		Code.put(Code.newarray);
		Code.put(1);

		// frame[0] = sourceArray
		Code.put(Code.dup);
		Code.loadConst(0);
		Code.load(mapIterator.obj);
		Code.put(Code.astore);

		// frame[1] = new DestinationType[sourceArray.length]
		Code.put(Code.dup);
		Code.loadConst(1);
		Code.load(mapIterator.obj);
		Code.put(Code.arraylength);
		Code.put(Code.newarray);
		Code.put(destinationElementType.equals(Tab.charType) ? 0 : 1);
		Code.put(Code.astore);

		// frame[2] = 0
		Code.put(Code.dup);
		Code.loadConst(2);
		Code.loadConst(0);
		Code.put(Code.astore);

		int loopStart = Code.pc;
		mapLoopStartStack.push(loopStart);

		/* iterator = frame[2], odnosno trenutni indeks. */
		Code.put(Code.dup);
		Code.loadConst(2);
		Code.put(Code.aload);
		Code.store(mapIterator.obj);

		/* while(frame[0].length > iterator) */
		Code.put(Code.dup);
		Code.loadConst(0);
		Code.put(Code.aload);
		Code.put(Code.arraylength);
		Code.load(mapIterator.obj);
		Code.putFalseJump(Code.gt, 0);
		mapExitJumpStack.push(Code.pc - 2);

		/* iterator = frame[0][frame[2]] */
		Code.put(Code.dup);
		Code.loadConst(0);
		Code.put(Code.aload);
		Code.load(mapIterator.obj);
		emitMapFindArrayLoad(sourceElementType);
		Code.store(mapIterator.obj);

		/*
		 * Pripremi destinationArray i index ispod rezultata Expr-a.
		 * Stek prije obilaska Expr-a:
		 *     frame, destinationArray, index
		 */
		Code.put(Code.dup);
		Code.loadConst(1);
		Code.put(Code.aload);          // frame, destinationArray
		Code.put(Code.dup2);           // frame, dest, frame, dest
		Code.put(Code.pop);            // frame, dest, frame
		Code.loadConst(2);
		Code.put(Code.aload);          // frame, dest, index
	}

	@Override
	public void visit(DesignatorStatement_map statement) {
		Struct destinationElementType = statement.getDesignator().obj
				.getType().getElemType();

		/* Stek: frame, destinationArray, index, ExprResult */
		emitMapFindArrayStore(destinationElementType);

		/* frame[2] = frame[2] + 1 */
		Code.put(Code.dup);
		Code.loadConst(2);
		Code.put(Code.dup2);
		Code.put(Code.aload);
		Code.loadConst(1);
		Code.put(Code.add);
		Code.put(Code.astore);

		Code.putJump(mapLoopStartStack.pop());
		Code.fixup(mapExitJumpStack.pop());

		/* destination = frame[1], zatim ukloni frame sa steka. */
		Code.put(Code.dup);
		Code.loadConst(1);
		Code.put(Code.aload);
		Code.store(statement.getDesignator().obj);
		Code.put(Code.pop);
	}

	@Override
	public void visit(DesignatorStatement_inc ds){
		if(ds.getDesignator().obj.getKind() == Obj.Elem) {
			Code.put(Code.dup2);
		} // obrati paznju zasto imamo ovo???
		Code.load(ds.getDesignator().obj);
		Code.loadConst(1);
		Code.put(Code.add);
		Code.store(ds.getDesignator().obj);
	}
	@Override
	public void visit(DesignatorStatement_dec ds){
		if(ds.getDesignator().obj.getKind() == Obj.Elem) {
			Code.put(Code.dup2);
		}// obrati paznju zasto imamo ovo???
		Code.load(ds.getDesignator().obj);
		Code.loadConst(1);
		Code.put(Code.sub);
		Code.store(ds.getDesignator().obj);
	}
	@Override
	public void visit(DesignatorStatement_ActPars ds) {
		int offset = ds.getDesignator().obj.getAdr() - Code.pc; // prije Code.call jer ce Code.put uvecati pc i skocilo bi se na prvi operand
		Code.put(Code.call);
		Code.put2(offset);
		if(ds.getDesignator().obj.getType() != Tab.noType) {
			Code.put(Code.pop);
		}
	}
	
	@Override
	public void visit(AddopTermList_add atla) {
		if(atla.getAddop() instanceof Addop_plus) {
			Code.put(Code.add);
		}else if(atla.getAddop() instanceof Addop_minus) {
			Code.put(Code.sub);
		}
	}


	@Override
	public void visit(AddopTermListSub_term term) {
		Code.put(Code.neg);
	}
	@Override
	public void visit(MulopFactorList_mul atla) {
		if(atla.getMulop() instanceof Mulop_mul) {
			Code.put(Code.mul);
		}else if(atla.getMulop() instanceof Mulop_div) {
			Code.put(Code.div);
		}else if(atla.getMulop() instanceof Mulop_mod) {
			Code.put(Code.rem);
		}
	}
	
	//skokovi
	@Override
	public void visit(CondFact_e condFact) {
		Code.loadConst(0);
		Code.putFalseJump(Code.ne, 0); // kontra uslov od ifa 
		skipCondFact.push(Code.pc - 2); // vrati se dva bajta unazad na drugu rijec prethodne instrukcije
	}
	@Override
	public void visit(CondFact_add condFact) {
		Code.putFalseJump(returnRelop(condFact.getRelop()), 0); // kontra uslov od ifa 
		skipCondFact.push(Code.pc - 2); // vrati se dva bajta unazad na drugu rijec prethodne instrukcije
	}
	@Override
	public void visit(CondTerm condTerm) {
		//jedan condTerm je kraj jednog ora ali je pocetak sljedeceg
		//tacne ulaze jer su one prosle cijeli jedan OR
		Code.putJump(0);// ne znam gdje skacem jer nisam dosla do THEN 
		skipCondition.push(Code.pc - 2);
		// ovdje vracam netacne jer je ispod mene sljedeci or 
		while(!skipCondFact.empty()) {
			Code.fixup(skipCondFact.pop());
		}	
	}
	@Override
	public void visit(Condition condition) {
		// netscni dolaze na ulaz conditions 
		//sve netacne sigurno dolaze ovdje
		Code.putJump(0);// baci ih na else.. nemaju sansu da budu vise tacne jer nema vise orova
		// vrati tacne
		elseJumpStack.push(Code.pc - 2);
		///THEN 
		// ovdje vrati sve one koje su bile tacne
		while(!skipCondition.empty()) {
			Code.fixup(skipCondition.pop());
		}
		//nastavlja tacna
	}
	@Override 
	public void visit(ElseToken elseToken) {
		//tacne
		Code.putJump(0);// besuslovno bacamo tacne jer one preskacu ovaj else
		Code.fixup(elseJumpStack.pop());
		elseJumpStack.push(Code.pc-2);
	}
	@Override 
	public void visit(ColonToken colonToken) {
		Code.putJump(0);
		Code.fixup(elseJumpStack.pop());
		elseJumpStack.push(Code.pc - 2);
	}
	@Override 
	public void visit(ExprTern expr) {
		Code.fixup(elseJumpStack.pop());
	}


	private Stack<Integer> forExitJump = new Stack<>();
	private Stack<Integer> forBodyJump = new Stack<>();
	private Stack<Integer> forPostStartAddr = new Stack<>();


	@Override
	
	public void visit(ForInitializer_DesignatorStatement forInit) {
	    forConditionStartAddr = Code.pc; // PC je sada iza i=0, tj. 13 ✓
	}

	@Override
	public void visit(ForInitializer_Epsilon forInit) {
	    forConditionStartAddr = Code.pc; // Nema inicijalizacije, PC ostaje isti ✓
	}

	@Override
	public void visit(ForCondition_Epsilon cond) {
	    Code.putJump(0);                    // skoci na BODY
	    forBodyJump.push(Code.pc - 2);
	    forExitJump.push(-1);
	    forPostStartAddr.push(Code.pc);     // post-statement pocinje ovdje (epsilon, znaci odmah)
	}

	@Override
	public void visit(ForCondition_Condition cond) {
	    Code.putJump(0);                    // skoci na BODY
	    forBodyJump.push(Code.pc - 2);
	    forExitJump.push(elseJumpStack.pop());
	    forPostStartAddr.push(Code.pc);     // post-statement pocinje odmah ovdje
	}

	@Override
	public void visit(ForPostStatement_DesignatorStatement statement) {
	    // Post-statement je generisan, sada dodaj skok nazad na uslov
	    Code.putJump(forConditionStartAddr);
	    // Popravi body jump -> trenutni PC je pocetak BODY
	    Code.fixup(forBodyJump.peek());
	}

	@Override
	public void visit(ForPostStatement_Epsilon statement) {
	    // Nema post-statementa, skok na uslov je na kraju tela (u Statement_for)
	    // Popravi body jump -> trenutni PC je pocetak BODY
	    Code.fixup(forBodyJump.peek());
	}

	@Override
	public void visit(Statement_for stmt) {
	    // Kraj tela - skoci na post-statement (ili direktno na uslov ako je epsilon)
	    //Code.putJump(forPostStartAddr.pop());
	    Code.putJump(forPostStartAddr.peek());
	    // Popravi exit jump -> END (trenutni PC)
	    int exitAddr = forExitJump.pop();
	    if (exitAddr != -1) {
	        Code.fixup(exitAddr);
	    }
	    while(!breakJumps.empty()) {
	    	Code.fixup(breakJumps.pop());
	    }
	    int postAddr = forPostStartAddr.pop();
	    while(!continueJumps.empty()) {
	    	int jumpAddr = continueJumps.pop();
	    	Code.put2(jumpAddr, postAddr - jumpAddr + 1);
	    	
	    }
	    forBodyJump.pop();
	}

	private Stack<Integer> breakJumps = new Stack<>();
	private Stack<Integer> continueJumps = new Stack<>();

	@Override
	public void visit(Statement_break stmt) {
	    Code.putJump(0);
	    breakJumps.push(Code.pc - 2); // fixup na END
	}

	@Override
	public void visit(Statement_continue stmt) {
	    Code.putJump(0);
	    continueJumps.push(Code.pc - 2); // fixup na POST
	}

	
}