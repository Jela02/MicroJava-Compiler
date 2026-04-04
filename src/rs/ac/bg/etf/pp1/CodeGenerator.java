package rs.ac.bg.etf.pp1;

import java.util.Stack;

import rs.ac.bg.etf.pp1.ast.*;
import rs.etf.pp1.mj.runtime.Code;
import rs.etf.pp1.symboltable.Tab;
import rs.etf.pp1.symboltable.concepts.Obj;
import rs.etf.pp1.symboltable.concepts.Struct;

public class CodeGenerator extends VisitorAdaptor 
{
	private int mainPC;
	

	public int getMainPc() {
		return this.mainPC;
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
	public void visit(Factor factor) {
		if(factor.getUnary() instanceof Unary_minus ) {
			Code.put(Code.neg);
		}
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
	public void visit(MulopFactorList_mul atla) {
		if(atla.getMulop() instanceof Mulop_mul) {
			Code.put(Code.mul);
		}else if(atla.getMulop() instanceof Mulop_div) {
			Code.put(Code.div);
		}else if(atla.getMulop() instanceof Mulop_mod) {
			Code.put(Code.rem);
		}
	}
	
	

}
